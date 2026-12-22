package com.gxbriel.soundo.waveform;

/** Local subprocess fixture for pipe backpressure and cancellation tests. */
public final class FfmpegPipeFixture {
    public static void main(String[] args) throws Exception {
        byte[] block = new byte[8192];
        for (int i = 0; i < 256; i++) System.err.write(block);
        System.err.flush();
        System.out.write(42);
        System.out.flush();
        Thread.sleep(60_000);
    }
}
