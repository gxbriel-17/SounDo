#!/usr/bin/env python3
"""Offline Linux/WSL JNI smoke test for #94; no Android device, no private audio.
Requires a JDK (javac/java), C compiler and ffmpeg with libmp3lame.
This tests native correctness/cancellation, NOT Android performance or release ABI.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

JAVA = r"""
package com.gxbriel.soundo.waveform;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

public final class NativeWaveformDecoder {
    static native long decodeMp3Fd(int fd, long duration,
        BooleanSupplier stop, float[] peaks, double[] squares, long[] counts);

    static final int N = 1024;
    static final class Result {
        final float[] peaks = new float[N];
        final double[] squares = new double[N];
        final long[] counts = new long[N];
        long duration;
        Result() {
            Arrays.fill(peaks, -1f);
            Arrays.fill(squares, -1);
            Arrays.fill(counts, -1);
        }
    }

    static Result decode(String path, long duration, BooleanSupplier stop) throws Exception {
        Result r = new Result();
        try (FileInputStream file = new FileInputStream(path)) {
            Field field = FileDescriptor.class.getDeclaredField("fd");
            field.setAccessible(true);
            int fd = field.getInt(file.getFD());
            r.duration = decodeMp3Fd(fd, duration, stop, r.peaks, r.squares, r.counts);
        }
        return r;
    }

    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static void rejected(Result r, String label) {
        require(r.duration < 0, label + ": unexpectedly accepted");
        for (int i = 0; i < N; i++) {
            require(r.peaks[i] == -1f && r.squares[i] == -1 && r.counts[i] == -1,
                label + ": partial output published");
        }
        System.out.println("PASS " + label);
    }

    static void accepted(Result r, String label) {
        require(Math.abs(r.duration - 3000L) <= 250L, label + ": invalid duration " + r.duration);
        long total = 0;
        double max = 0;
        for (int i = 0; i < N; i++) {
            require(Float.isFinite(r.peaks[i]) && r.peaks[i] >= 0f && r.peaks[i] <= 1f,
                label + ": invalid peak " + i);
            require(Double.isFinite(r.squares[i]) && r.squares[i] >= 0 && r.counts[i] > 0,
                label + ": invalid statistics " + i);
            require(r.squares[i] <= r.counts[i] * (double)r.peaks[i] * r.peaks[i] + 1e-6,
                label + ": RMS exceeds peak");
            total += r.counts[i];
            max = Math.max(max, r.peaks[i]);
        }
        require(total > 2L * 44100L * 2 && max > 0.02, label + ": insufficient real audio");
        // Test fixture has loud antiphase stereo in its middle second, not fake peaks.
        double middle = 0;
        double edges = 0;
        for (int i = 0; i < N; i++) {
            if (i > N * 2 / 5 && i < N * 3 / 5) middle += r.peaks[i];
            if (i < N / 5 || i > N * 4 / 5) edges += r.peaks[i];
        }
        require(middle > edges, label + ": antiphase audio disappeared or wrong time placement");
        System.out.println("PASS " + label + " duration=" + r.duration + " samples=" + total);
    }

    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        Result tagged = decode(args[1], 3000L, () -> false);
        accepted(tagged, "tagged MP3");
        accepted(decode(args[2], 3000L, () -> false), "headerless MP3");
        rejected(decode(args[1], 9000L, () -> false), "duration mismatch");
        rejected(decode(args[3], 3000L, () -> false), "truncated MP3");
        rejected(decode(args[1], 3000L, () -> true), "cancel before init");
        AtomicInteger checks = new AtomicInteger();
        rejected(decode(args[2], 3000L, () -> checks.incrementAndGet() >= 5),
            "cancel during native work");
        require(checks.get() >= 5, "cancellation callback not reached");
        accepted(decode(args[1], 3000L, () -> false), "decode after cancellation");
    }
}
"""

def run(*args):
    subprocess.run([str(x) for x in args], check=True)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    args = parser.parse_args()
    root = args.root.resolve()
    javac = shutil.which("javac")
    java = shutil.which("java")
    cc = shutil.which(os.environ.get("CC", "cc"))
    ffmpeg = shutil.which("ffmpeg")
    if not all((javac, java, cc, ffmpeg)):
        parser.error("Linux/WSL with JDK, cc and ffmpeg is required; no tests ran.")
    java_home = Path(os.environ.get("JAVA_HOME", Path(javac).resolve().parents[1]))
    cpp = root / "app/src/main/cpp"
    source = cpp / "soundo_waveform_jni.c"
    if not source.is_file() or not (cpp / "third_party/dr_mp3.h").is_file():
        parser.error("Run from the #95/#94 native decoder branch.")
    with tempfile.TemporaryDirectory(prefix="soundo-native-smoke-") as tmp:
        d = Path(tmp)
        # Native source includes android/log.h but does not use logging APIs in this revision.
        (d / "android").mkdir()
        (d / "android/log.h").write_text("/* host-only stub; no Android API calls */\n")
        lib = d / "libsoundo_waveform.so"
        run(cc, "-std=gnu99", "-O2", "-fPIC", "-shared", "-I", java_home / "include",
            "-I", java_home / "include/linux", "-I", d, source, "-lm", "-o", lib)
        java_src = d / "NativeWaveformDecoder.java"
        java_src.write_text(JAVA)
        run(javac, "-d", d, java_src)
        tagged, headerless, cut = d / "tagged.mp3", d / "headerless.mp3", d / "truncated.mp3"
        # Three seconds; silence, antiphase stereo tone, silence. Synthetic fixture, no real music.
        signal = "aevalsrc=if(between(t\\,1\\,2)\\,0.5*sin(2*PI*440*t)\\,0)|if(between(t\\,1\\,2)\\,-0.5*sin(2*PI*440*t)\\,0):s=44100:d=3"
        for path, xing in ((tagged, "1"), (headerless, "0")):
            run(ffmpeg, "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i", signal,
                "-c:a", "libmp3lame", "-b:a", "128k", "-write_xing", xing, path)
        data = tagged.read_bytes()
        cut.write_bytes(data[:len(data)//2])
        run(java, "--add-opens", "java.base/java.io=ALL-UNNAMED", "-cp", d,
            "com.gxbriel.soundo.waveform.NativeWaveformDecoder", lib, tagged, headerless, cut)

if __name__ == "__main__":
    main()
