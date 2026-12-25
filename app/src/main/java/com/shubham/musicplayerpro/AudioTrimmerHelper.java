package com.shubham.musicplayerpro;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;

public final class AudioTrimmerHelper {
    private AudioTrimmerHelper() {}

    public static Uri trimToRingtone(Context context, AudioModel song, long startMs, long endMs) throws Exception {
        if (context == null || song == null) {
            throw new IllegalArgumentException("Invalid track");
        }
        if (endMs <= startMs + 1000L) {
            throw new IllegalArgumentException("Clip must be at least 1 second long");
        }

        MediaExtractor extractor = new MediaExtractor();
        File tempOut = null;
        try {
            extractor.setDataSource(song.getPath());
            int audioTrackIndex = -1;
            MediaFormat audioFormat = null;
            String mime = "";
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String m = format.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    audioTrackIndex = i;
                    audioFormat = format;
                    mime = m;
                    break;
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) {
                throw new IllegalStateException("No audio track found in file");
            }
            extractor.selectTrack(audioTrackIndex);

            boolean isMp3 = "audio/mpeg".equalsIgnoreCase(mime);
            String ext = isMp3 ? ".mp3" : ".m4a";
            String outMime = isMp3 ? "audio/mpeg" : "audio/mp4";
            String safeName = song.getTitle().replaceAll("[^a-zA-Z0-9._-]", "_");
            if (safeName.length() > 36) safeName = safeName.substring(0, 36);
            String displayName = safeName + "_ringtone_" + System.currentTimeMillis() + ext;

            tempOut = new File(context.getCacheDir(), displayName);
            long startUs = startMs * 1000L;
            long endUs = endMs * 1000L;
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);

            int maxInputSize = audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)
                    ? Math.max(64 * 1024, audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                    : 256 * 1024;
            ByteBuffer buffer = ByteBuffer.allocate(maxInputSize);

            if (isMp3) {
                try (FileOutputStream fos = new FileOutputStream(tempOut)) {
                    byte[] bytes = new byte[maxInputSize];
                    while (true) {
                        int sampleSize = extractor.readSampleData(buffer, 0);
                        if (sampleSize < 0) break;
                        long sampleTime = extractor.getSampleTime();
                        if (sampleTime > endUs) break;
                        if (sampleTime >= startUs) {
                            buffer.position(0);
                            buffer.get(bytes, 0, sampleSize);
                            fos.write(bytes, 0, sampleSize);
                        }
                        extractor.advance();
                    }
                    fos.flush();
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                MediaMuxer muxer = new MediaMuxer(tempOut.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                try {
                    int muxTrack = muxer.addTrack(audioFormat);
                    muxer.start();
                    android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
                    long firstSampleUs = -1L;
                    while (true) {
                        int sampleSize = extractor.readSampleData(buffer, 0);
                        if (sampleSize < 0) break;
                        long sampleTime = extractor.getSampleTime();
                        if (sampleTime > endUs) break;
                        if (sampleTime >= startUs) {
                            if (firstSampleUs < 0) firstSampleUs = sampleTime;
                            info.offset = 0;
                            info.size = sampleSize;
                            info.presentationTimeUs = Math.max(0L, sampleTime - firstSampleUs);
                            info.flags = extractor.getSampleFlags();
                            muxer.writeSampleData(muxTrack, buffer, info);
                        }
                        extractor.advance();
                    }
                    muxer.stop();
                } finally {
                    muxer.release();
                }
            } else {
                throw new UnsupportedOperationException("Trimming this format requires Android 4.3+");
            }

            if (!tempOut.exists() || tempOut.length() == 0) {
                throw new IllegalStateException("Trimmed output is empty");
            }

            return publishToRingtoneMediaStore(context, tempOut, displayName, song.getTitle() + " (Ringtone)", outMime, endMs - startMs);
        } finally {
            extractor.release();
            if (tempOut != null && tempOut.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempOut.delete();
            }
        }
    }

    private static Uri publishToRingtoneMediaStore(Context context, File sourceFile, String fileName,
                                                   String title, String mimeType, long durationMs) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, fileName);
            values.put(MediaStore.Audio.Media.TITLE, title);
            values.put(MediaStore.Audio.Media.MIME_TYPE, mimeType);
            values.put(MediaStore.Audio.Media.DURATION, durationMs);
            values.put(MediaStore.Audio.Media.IS_RINGTONE, 1);
            values.put(MediaStore.Audio.Media.IS_MUSIC, 0);
            values.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES);
            values.put(MediaStore.Audio.Media.IS_PENDING, 1);

            Uri uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException("Failed to create MediaStore ringtone entry");

            try (OutputStream os = resolver.openOutputStream(uri);
                 FileInputStream fis = new FileInputStream(sourceFile)) {
                if (os == null) throw new IllegalStateException("Unable to open ringtone output stream");
                byte[] buf = new byte[8192];
                int read;
                while ((read = fis.read(buf)) != -1) {
                    os.write(buf, 0, read);
                }
                os.flush();
            }

            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Audio.Media.IS_PENDING, 0);
            resolver.update(uri, ready, null, null);
            return uri;
        }

        File ringtonesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES);
        if (!ringtonesDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            ringtonesDir.mkdirs();
        }
        File destFile = new File(ringtonesDir, fileName);
        try (FileInputStream fis = new FileInputStream(sourceFile);
             FileOutputStream fos = new FileOutputStream(destFile)) {
            byte[] buf = new byte[8192];
            int read;
            while ((read = fis.read(buf)) != -1) {
                fos.write(buf, 0, read);
            }
            fos.flush();
        }

        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DATA, destFile.getAbsolutePath());
        values.put(MediaStore.MediaColumns.TITLE, title);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
        values.put(MediaStore.MediaColumns.SIZE, destFile.length());
        values.put(MediaStore.Audio.Media.DURATION, durationMs);
        values.put(MediaStore.Audio.Media.IS_RINGTONE, true);
        values.put(MediaStore.Audio.Media.IS_MUSIC, false);
        Uri inserted = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
        if (inserted != null) {
            return inserted;
        }
        MediaScannerConnection.scanFile(context, new String[]{destFile.getAbsolutePath()}, new String[]{mimeType}, null);
        return Uri.fromFile(destFile);
    }
}
