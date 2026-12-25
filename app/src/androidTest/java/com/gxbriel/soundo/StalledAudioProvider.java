package com.gxbriel.soundo;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Test APK only. Supplies a WAV stream that deliberately stops before EOF. */
public final class StalledAudioProvider extends ContentProvider {
    private final AtomicBoolean opened = new AtomicBoolean();
    private final CountDownLatch release = new CountDownLatch(1);

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            opened.set(true);
            Thread writer = new Thread(() -> {
                try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                    ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
                    header.put(new byte[]{'R','I','F','F'}).putInt(10_000_036);
                    header.put(new byte[]{'W','A','V','E','f','m','t',' '}).putInt(16);
                    header.putShort((short) 1).putShort((short) 2).putInt(11025).putInt(44100);
                    header.putShort((short) 4).putShort((short) 16);
                    header.put(new byte[]{'d','a','t','a'}).putInt(10_000_000);
                    out.write(header.array());
                    out.write(new byte[65536]);
                    out.flush();
                    release.await(15, TimeUnit.SECONDS);
                } catch (Exception ignored) { }
            });
            writer.setDaemon(true);
            writer.start();
            return pipe[0];
        } catch (java.io.IOException e) {
            throw new java.io.FileNotFoundException(e.toString());
        }
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if ("release".equals(method)) release.countDown();
        Bundle result = new Bundle();
        result.putBoolean("opened", opened.get());
        return result;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { return null; }
    @Override public String getType(Uri uri) { return "audio/wav"; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
