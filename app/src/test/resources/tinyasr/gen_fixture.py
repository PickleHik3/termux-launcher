"""features_103x80.f32: TinyASR's log-mel frames of ParakeetFeaturesTest.fixtureSignal()'s first second and a quarter, from
the reference (tinyasr.py of huggingface.co/litert-community/TinyASR). usage: gen_fixture.py DIR_OF_tinyasr.py"""
import os, sys
import numpy as np
sys.path.insert(0, sys.argv[1])
import tinyasr


def signal(n):
    out, state = np.zeros(n), 12345
    for i in range(n):
        t = i / 16000.0
        state = (state * 1103515245 + 12345) % (1 << 31)
        x = 0.0
        if t < 2.5: x += 0.3 * np.sin(2 * np.pi * 220.0 * t)
        if 1.0 <= t < 3.5: x += 0.2 * np.sin(2 * np.pi * (500.0 * t + 200.0 * t * t))
        out[i] = np.floor(x * 32767.0 + 0.5) / 32768.0
    return out.astype(np.float32)


x = np.concatenate((signal(20000), np.zeros(12800, np.float32)))
x = np.pad(x, (0, -(len(x) + 80 - 1120) % 2560))
tinyasr.log_mel(x)[:103].astype("<f4").tofile(os.path.join(os.path.dirname(os.path.abspath(__file__)), "features_103x80.f32"))
print(len(x), tinyasr.log_mel(x).shape)
