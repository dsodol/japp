package com.sodol.infra;

import com.sigpwned.chardet4j.Chardet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Utility for reading text files with automatic charset detection.
 * Uses chardet4j for detection, with lenient fallback that never fails.
 */
public class FileEncodingUtils {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Read file with automatic charset detection.
     * Never throws on encoding issues - falls back to lenient decoding with replacement chars.
     */
    public static String readWithDetection(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return decodeWithDetection(bytes);
    }

    /**
     * Decode byte array with automatic charset detection.
     * Never throws on encoding issues - falls back to lenient decoding with replacement chars.
     */
    public static String decodeWithDetection(byte[] bytes) {
        // Try chardet4j detection
        Optional<Charset> detected = Chardet.detectCharset(bytes);
        if (detected.isPresent()) {
            Charset charset = detected.get();
            log.trace("Detected charset: {}", charset.name());
            try {
                return decodeStrict(bytes, charset);
            } catch (CharacterCodingException e) {
                log.debug("Detected charset {} failed to decode, trying fallbacks", charset.name());
            }
        }

        // Try UTF-8 strict
        try {
            return decodeStrict(bytes, StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            log.trace("UTF-8 strict decoding failed");
        }

        // Final fallback: lenient ISO-8859-1 (single-byte, never fails)
        // ISO-8859-1 maps bytes 0-255 directly to Unicode codepoints
        log.debug("Using lenient ISO-8859-1 fallback");
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    /**
     * Decode bytes strictly - throws on invalid sequences.
     */
    private static String decodeStrict(byte[] bytes, Charset charset) throws CharacterCodingException {
        CharsetDecoder decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT);
        CharBuffer result = decoder.decode(ByteBuffer.wrap(bytes));
        return result.toString();
    }
}
