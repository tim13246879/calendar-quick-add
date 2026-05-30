package com.example.calendarquickadd;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

final class ImagePreprocessor {
    private static final int MAX_DIMENSION = 1600;
    private static final int JPEG_QUALITY = 88;

    private ImagePreprocessor() {
    }

    static ProcessedImage fromUri(ContentResolver resolver, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) {
                throw new IllegalArgumentException("Could not open image.");
            }
            BitmapFactory.decodeStream(input, null, bounds);
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IllegalArgumentException("Unsupported image file.");
        }

        BitmapFactory.Options decode = new BitmapFactory.Options();
        decode.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) {
                throw new IllegalArgumentException("Could not open image.");
            }
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, decode);
            if (bitmap == null) {
                throw new IllegalArgumentException("Could not decode image.");
            }

            Bitmap scaled = scaleIfNeeded(bitmap);
            if (scaled != bitmap) {
                bitmap.recycle();
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output);
            if (!scaled.isRecycled()) {
                scaled.recycle();
            }

            byte[] bytes = output.toByteArray();
            return new ProcessedImage(bytes, Base64.encodeToString(bytes, Base64.NO_WRAP), "image/jpeg");
        }
    }

    private static int sampleSize(int width, int height) {
        int sample = 1;
        while ((width / sample) > MAX_DIMENSION * 2 || (height / sample) > MAX_DIMENSION * 2) {
            sample *= 2;
        }
        return sample;
    }

    private static Bitmap scaleIfNeeded(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int max = Math.max(width, height);
        if (max <= MAX_DIMENSION) {
            return bitmap;
        }

        float ratio = MAX_DIMENSION / (float) max;
        int newWidth = Math.max(1, Math.round(width * ratio));
        int newHeight = Math.max(1, Math.round(height * ratio));
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true);
    }

    static final class ProcessedImage {
        final byte[] bytes;
        final String base64;
        final String mimeType;

        ProcessedImage(byte[] bytes, String base64, String mimeType) {
            this.bytes = bytes;
            this.base64 = base64;
            this.mimeType = mimeType;
        }
    }
}
