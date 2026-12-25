package com.shubham.musicplayerpro;

import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AlbumArtLoader {
    private static final int MAX_MEMORY_KB = (int) (Runtime.getRuntime().maxMemory() / 1024);
    private static final int CACHE_SIZE_KB = Math.max(4096, MAX_MEMORY_KB / 8);

    private static final LruCache<String, Bitmap> memoryCache = new LruCache<String, Bitmap>(CACHE_SIZE_KB) {
        @Override
        protected int sizeOf(String key, Bitmap bitmap) {
            return bitmap.getByteCount() / 1024;
        }
    };

    private static final ExecutorService executor = Executors.newFixedThreadPool(3);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private AlbumArtLoader() {}

    public static void loadAlbumArt(Context context, AudioModel song, ImageView imageView, int targetSizePx, int placeholderResId) {
        if (song == null || imageView == null) return;
        String cacheKey = buildCacheKey(song, targetSizePx);
        imageView.setTag(cacheKey);

        Bitmap cached = memoryCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }

        imageView.setImageResource(placeholderResId);
        final Context appContext = context.getApplicationContext();

        executor.execute(() -> {
            Bitmap bitmap = loadBitmapInternal(appContext, song, targetSizePx);
            if (bitmap != null) {
                memoryCache.put(cacheKey, bitmap);
                mainHandler.post(() -> {
                    Object tag = imageView.getTag();
                    if (cacheKey.equals(tag)) {
                        imageView.setImageBitmap(bitmap);
                    }
                });
            }
        });
    }

    public static Bitmap loadSync(Context context, AudioModel song, int targetSizePx) {
        if (song == null) return null;
        String cacheKey = buildCacheKey(song, targetSizePx);
        Bitmap cached = memoryCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        Bitmap bitmap = loadBitmapInternal(context.getApplicationContext(), song, targetSizePx);
        if (bitmap != null) {
            memoryCache.put(cacheKey, bitmap);
        }
        return bitmap;
    }

    private static String buildCacheKey(AudioModel song, int sizePx) {
        if (song.getArtworkUrl() != null && !song.getArtworkUrl().isEmpty()) {
            return "url_" + song.getArtworkUrl() + "_" + sizePx;
        }
        String idPart = song.getAlbumId() > 0 ? ("album_" + song.getAlbumId()) : ("path_" + song.getPath());
        return idPart + "_" + sizePx;
    }

    private static Bitmap loadBitmapInternal(Context context, AudioModel song, int targetSizePx) {
        // 0. Remote artwork URL for Radio / Podcasts
        if (song.getArtworkUrl() != null && !song.getArtworkUrl().isEmpty()) {
            java.net.HttpURLConnection conn = null;
            try {
                java.net.URL url = new java.net.URL(song.getArtworkUrl());
                conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(5000);
                conn.setInstanceFollowRedirects(true);
                if (conn.getResponseCode() == 200) {
                    try (InputStream is = conn.getInputStream()) {
                        byte[] bytes = readAllBytes(is);
                        if (bytes != null && bytes.length > 0) {
                            Bitmap decoded = decodeSampledBitmap(bytes, targetSizePx, targetSizePx);
                            if (decoded != null) return decoded;
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
            return null;
        }

        if (song.isRemoteUrl()) {
            return null;
        }

        // 1. Try MediaStore album art URI first (fast)
        if (song.getAlbumId() > 0) {
            try {
                Uri albumArtUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"), song.getAlbumId());
                try (InputStream is = context.getContentResolver().openInputStream(albumArtUri)) {
                    if (is != null) {
                        byte[] bytes = readAllBytes(is);
                        if (bytes != null && bytes.length > 0) {
                            Bitmap decoded = decodeSampledBitmap(bytes, targetSizePx, targetSizePx);
                            if (decoded != null) return decoded;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Fallback to embedded picture inside audio file
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(song.getPath());
            byte[] artBytes = retriever.getEmbeddedPicture();
            if (artBytes != null && artBytes.length > 0) {
                return decodeSampledBitmap(artBytes, targetSizePx, targetSizePx);
            }
        } catch (Exception ignored) {
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static byte[] readAllBytes(InputStream is) {
        try {
            byte[] buffer = new byte[8192];
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            int read;
            while ((read = is.read(buffer)) != -1) {
                baos.write(buffer, 0, read);
            }
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap decodeSampledBitmap(byte[] data, int reqWidth, int reqHeight) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);

        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    private static int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        int height = options.outHeight;
        int width = options.outWidth;
        int inSampleSize = 1;
        if (height > reqHeight || width > reqWidth) {
            int halfHeight = height / 2;
            int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }
}
