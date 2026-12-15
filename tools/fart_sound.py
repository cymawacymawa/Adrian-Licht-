"""Synthetisiert Furz-Geräusche: flatternde Lippen-Pulse (tiefe, schwankende Tonhöhe),
gefiltert durch eine dumpfe Resonanz, mit Flatter-Modulation und etwas Rauschen."""
import numpy as np, wave, sys

SR = 22050
rng = np.random.default_rng(7)

def onepole_lp(x, fc):
    a = np.exp(-2*np.pi*fc/SR); y = np.zeros_like(x); s = 0.0
    for i, v in enumerate(x):
        s = (1-a)*v + a*s; y[i] = s
    return y

def resonator(x, f, q):
    # Zweipol-Resonator (Bandpass-artig)
    w = 2*np.pi*f/SR; r = np.exp(-w/(2*q))
    a1, a2 = -2*r*np.cos(w), r*r
    y = np.zeros_like(x); y1 = y2 = 0.0
    for i, v in enumerate(x):
        yy = v - a1*y1 - a2*y2; y[i] = yy; y2, y1 = y1, yy
    return y

def fart(dur, f_start, f_end, flutter_hz, wet=0.25, seed=0, tail=0.6):
    r = np.random.default_rng(seed)
    n = int(dur*SR); t = np.arange(n)/SR
    # Tonhöhe: Verlauf + Zittern
    f = f_start + (f_end-f_start)*(t/dur)**0.8
    f *= 1 + 0.12*np.sin(2*np.pi*3.1*t + r.uniform(0,6)) + 0.05*r.standard_normal(n).cumsum()/np.sqrt(np.arange(1,n+1))
    # Pulsfolge (jede Periode ein kurzer, abklingender Stoß)
    phase = np.cumsum(f/SR)
    frac = phase - np.floor(phase)
    pulses = np.exp(-frac*9.0) * (1 + 0.35*r.standard_normal(n))
    pulses -= pulses.mean()
    # Flattern (unregelmäßiges Öffnen/Schließen)
    flut = 0.72 + 0.28*np.sign(np.sin(2*np.pi*flutter_hz*t + 3*np.sin(2*np.pi*1.3*t) + np.cumsum(r.standard_normal(n))*0.02))
    flut = onepole_lp(flut, 35)
    sig = pulses*flut
    # feuchtes Rauschen
    noise = onepole_lp(r.standard_normal(n), 900) * wet * (0.4 + 0.6*flut)
    sig = sig + noise
    # dumpfe Resonanzen
    sig = 0.7*resonator(sig, 180, 3) + 0.5*resonator(sig, 420, 4) + 0.15*resonator(sig, 950, 5)
    sig = onepole_lp(sig, 2500)
    # Hüllkurve: schneller Einsatz, Ausklingen
    env = np.minimum(1, t/0.02) * np.clip((dur - t)/(dur*tail), 0, 1)**0.7
    env *= 1 + 0.25*np.sin(2*np.pi*5.3*t)
    sig *= env
    sig /= np.max(np.abs(sig)) + 1e-9
    return (sig*0.92*32767).astype(np.int16)

def save(name, data):
    with wave.open(name, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(data.tobytes())

out = sys.argv[1]
save(f"{out}/fart_on.wav",  fart(0.95, 115, 68, 14, wet=0.22, seed=3))
save(f"{out}/fart_off.wav", fart(0.38, 150, 120, 22, wet=0.30, seed=11, tail=0.8))
print("ok")
