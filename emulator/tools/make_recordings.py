"""Makes the recordings of the sound floppy, 8 bits, mono. Usage: make_recordings.py DIRECTORY"""
import math, random, struct, sys

RATE = 11025


def bell(t, pitch):
    return sum(level * math.sin(2 * math.pi * pitch * part * t) * math.exp(-t * fade)
               for part, level, fade in ((1, .5, 2.5), (2.76, .25, 4), (5.4, .12, 7)))


def save(name, seconds, sound):
    noise = random.Random(1)
    samples = bytes(max(0, min(255, round(128 + 120 * sound(i / RATE) + noise.random() - .5))) for i in range(int(seconds * RATE)))
    with open(f'{sys.argv[1]}/{name}', 'wb') as out:
        out.write(b'RIFF' + struct.pack('<I', 36 + len(samples)) + b'WAVEfmt ' + struct.pack('<IHHIIHH', 16, 1, 1, RATE, RATE, 1, 8)
                  + b'data' + struct.pack('<I', len(samples)) + samples)


save('DINGDONG.WAV', 2.2, lambda t: bell(t, 660) + (bell(t - .55, 523) if t > .55 else 0))
save('ALARM.WAV', 2, lambda t: .7 * math.tanh(3 * math.sin(2 * math.pi * (700 * t - 40 * math.cos(2 * math.pi * 2 * t)))))
