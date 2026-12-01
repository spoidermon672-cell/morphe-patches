/*
 * Copyright 2026 Morphe.
 *
 * Download request approach from PipeLoad's pinned NewPipeExtractor:
 * https://github.com/r-i-s-u/NewPipeExtractor/tree/2f7d9da4ce82248637fdd3f8025086bd345f7fc2
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */
package app.morphe.extension.shared.spoof.requests;

import androidx.annotation.Nullable;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.function.Function;

import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.Format;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.StreamingData;

/** Prepares PipeLoad-style direct streams while preserving the app's protobuf metadata. */
final class PipeLoadStreams {
    private static final SecureRandom RANDOM = new SecureRandom();

    private PipeLoadStreams() {
    }

    static String newNonce(int byteCount) {
        byte[] bytes = new byte[byteCount];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Nullable
    static StreamingData prepare(StreamingData data, String nonce, boolean music,
                                 Function<StreamingData, StreamingData> decipher) {
        boolean encrypted = false;
        for (Format format : data.getAdaptiveFormatsList()) {
            String url = format.getUrl();
            if (!format.getSignatureCipher().isEmpty() || url.matches(".*[?&]n=[^&]*.*")) {
                encrypted = true;
                break;
            }
        }
        if (encrypted) {
            try {
                data = decipher.apply(data);
            } catch (RuntimeException ignored) {
                return null;
            }
            if (data == null) return null;
        }

        StreamingData.Builder result = data.toBuilder().clearAdaptiveFormats();
        boolean hasAudio = false;
        boolean hasVideo = false;
        for (Format format : data.getAdaptiveFormatsList()) {
            String url = format.getUrl();
            if (url.isEmpty() || !format.getSignatureCipher().isEmpty()) continue;
            int fragment = url.indexOf('#');
            String base = fragment < 0 ? url : url.substring(0, fragment);
            String suffix = fragment < 0 ? "" : url.substring(fragment);
            String withNonce = base + (base.contains("?") ? "&" : "?") + "cpn=" + nonce + suffix;
            result.addAdaptiveFormats(format.toBuilder().setUrl(withNonce));
            String mimeType = format.getMimeType();
            hasAudio |= mimeType.startsWith("audio/") && (music || !mimeType.startsWith("audio/webm"));
            hasVideo |= mimeType.startsWith("video/");
        }
        return hasAudio && (music || hasVideo) ? result.build() : null;
    }
}
