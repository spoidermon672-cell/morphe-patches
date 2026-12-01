package app.morphe.extension.shared.spoof.requests;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;

import org.junit.Test;

import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.Format;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.StreamingData;

public class PipeLoadStreamsTest {
    private static Format audio(String url) {
        return Format.newBuilder().setItag(140).setMimeType("audio/mp4").setUrl(url)
                .setContentLength(1234).build();
    }

    @Test
    public void preservesFormatMetadataAndAddsNonce() {
        StreamingData input = StreamingData.newBuilder().addAdaptiveFormats(audio("https://example.test/a?x=1#frag"))
                .addAdaptiveFormats(Format.newBuilder().setItag(137).setMimeType("video/mp4")
                        .setUrl("https://example.test/v"))
                .build();
        StreamingData output = PipeLoadStreams.prepare(input, "abc", false, data -> { throw new AssertionError(); });
        assertNotNull(output);
        assertEquals("https://example.test/a?x=1&cpn=abc#frag", output.getAdaptiveFormats(0).getUrl());
        assertEquals(1234, output.getAdaptiveFormats(0).getContentLength());
        assertEquals(140, output.getAdaptiveFormats(0).getItag());
        assertEquals("https://example.test/v?cpn=abc", output.getAdaptiveFormats(1).getUrl());
        assertEquals("https://example.test/a?x=1#frag", input.getAdaptiveFormats(0).getUrl());
    }

    @Test
    public void decipherFailureOrMissingAudioDoesNotReturnUnusableStreams() {
        StreamingData encrypted = StreamingData.newBuilder().addAdaptiveFormats(audio("https://example.test/a?n=x")).build();
        assertNull(PipeLoadStreams.prepare(encrypted, "abc", true, data -> null));
        assertNull(PipeLoadStreams.prepare(encrypted, "abc", true, data -> { throw new IllegalStateException(); }));
        StreamingData video = StreamingData.newBuilder().addAdaptiveFormats(
                Format.newBuilder().setMimeType("video/mp4").setUrl("https://example.test/v")).build();
        assertNull(PipeLoadStreams.prepare(video, "abc", false, data -> data));
        StreamingData webmOnly = StreamingData.newBuilder().addAdaptiveFormats(
                Format.newBuilder().setMimeType("audio/webm").setUrl("https://example.test/a"))
                .addAdaptiveFormats(video.getAdaptiveFormats(0)).build();
        assertNull(PipeLoadStreams.prepare(webmOnly, "abc", false, data -> data));
        assertNotNull(PipeLoadStreams.prepare(webmOnly, "abc", true, data -> data));
        assertNull(PipeLoadStreams.prepare(StreamingData.newBuilder().addAdaptiveFormats(audio("https://example.test/a"))
                .build(), "abc", false, data -> data));
    }

    @Test
    public void usesDecipheredUrlAndDiscardsUnresolvedCipher() {
        StreamingData encrypted = StreamingData.newBuilder().addAdaptiveFormats(audio("https://example.test/a?n=x")).build();
        StreamingData decoded = StreamingData.newBuilder().addAdaptiveFormats(audio("https://example.test/a?n=decoded"))
                .addAdaptiveFormats(Format.newBuilder().setMimeType("video/mp4").setSignatureCipher("s=x"))
                .build();
        StreamingData output = PipeLoadStreams.prepare(encrypted, "abc", true, data -> decoded);
        assertNotNull(output);
        assertEquals(1, output.getAdaptiveFormatsCount());
        assertEquals("https://example.test/a?n=decoded&cpn=abc", output.getAdaptiveFormats(0).getUrl());
    }

    @Test
    public void preservesUnrecognizedFormatFields() throws Exception {
        Format original = audio("https://example.test/a");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(original.toByteArray());
        // An unknown varint field, as received from the YouTube player response.
        bytes.write(new byte[] {(byte) 0xB8, 0x3E, 0x7B});
        Format withUnknownField = Format.parseFrom(bytes.toByteArray());
        StreamingData input = StreamingData.newBuilder().addAdaptiveFormats(withUnknownField).build();
        StreamingData output = PipeLoadStreams.prepare(input, "abc", true, data -> data);
        assertNotNull(output);
        assertEquals(withUnknownField, output.getAdaptiveFormats(0).toBuilder()
                .setUrl(original.getUrl()).build());
    }

    @Test
    public void nonceMatchesPipeLoadAlphabetAndLengths() {
        assertTrue(PipeLoadStreams.newNonce(12).matches("[A-Za-z0-9_-]{16}"));
        assertTrue(PipeLoadStreams.newNonce(9).matches("[A-Za-z0-9_-]{12}"));
    }
}
