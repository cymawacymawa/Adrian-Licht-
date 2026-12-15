package de.adrian.licht;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Quadratisches Video in Dauerschleife mit runden Ecken. Tippen schaltet den Ton an/aus. */
final class ChillVideo extends FrameLayout implements TextureView.SurfaceTextureListener {

    private final TextureView texture;
    private final TextView soundBadge;
    private MediaPlayer player;
    private Surface surface;
    private boolean soundOn = false;
    private boolean wantPlaying = true;

    ChillVideo(Context ctx) {
        super(ctx);
        final float radius = dp(22);
        setBackgroundColor(Color.BLACK);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        setElevation(dp(6));

        texture = new TextureView(ctx);
        texture.setSurfaceTextureListener(this);
        addView(texture, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        soundBadge = new TextView(ctx);
        soundBadge.setTextColor(Color.WHITE);
        soundBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        soundBadge.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Color.parseColor("#88000000"));
        pill.setCornerRadius(dp(14));
        soundBadge.setBackground(pill);
        LayoutParams bp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START);
        bp.setMargins(dp(10), dp(10), dp(10), dp(10));
        addView(soundBadge, bp);
        updateBadge();

        setClickable(true);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                soundOn = !soundOn;
                applyVolume();
                updateBadge();
            }
        });
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // immer quadratisch
        super.onMeasure(widthMeasureSpec, widthMeasureSpec);
    }

    void resume() {
        wantPlaying = true;
        if (player != null) player.start();
        else if (surface != null) startPlayer();
    }

    void pause() {
        wantPlaying = false;
        if (player != null && player.isPlaying()) player.pause();
    }

    private void startPlayer() {
        try {
            player = new MediaPlayer();
            AssetFileDescriptor afd = getResources().openRawResourceFd(R.raw.chill);
            player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            player.setSurface(surface);
            player.setLooping(true);
            applyVolume();
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    if (wantPlaying) mp.start();
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            releasePlayer();
        }
    }

    private void applyVolume() {
        if (player != null) {
            float v = soundOn ? 1f : 0f;
            player.setVolume(v, v);
        }
    }

    private void updateBadge() {
        soundBadge.setText(soundOn ? "🔊 Ton an" : "🔇 Tippen für Ton");
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        surface = new Surface(st);
        if (wantPlaying) startPlayer();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        releasePlayer();
        if (surface != null) {
            surface.release();
            surface = null;
        }
        return true;
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture st) {}

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
