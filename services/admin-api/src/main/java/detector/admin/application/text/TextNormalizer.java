package detector.admin.application.text;

import java.text.Normalizer;
import java.util.BitSet;

/**
 * Normalizacja tekstu według reguły v1 ({@code contracts/text/normalization.v1.md}, U-27, ADR-0026).
 *
 * <p>Implementacja referencyjna jest w Pythonie ({@code detector_features.text}); obie muszą odtwarzać wektory
 * {@code contracts/text/vectors.v1.json} bit w bit. Rozjazd psuje kontrolę duplikatów, wykluczenie zbioru testowego
 * i podział grupowy bez żadnego błędu, dlatego nie używamy {@link String#strip()} ani {@link String#trim()}: obcinają
 * inne znaki niż reguła (np. {@code strip()} obcina U+001C–U+001F, a reguła nie).
 */
public final class TextNormalizer {

    /** Wersja reguły; nowa wersja to nowy plik reguły i nowe wektory. */
    public static final String VERSION = "1";

    /**
     * Znaki obcinane na brzegach: właściwość Unicode {@code White_Space} oraz U+FEFF (krok 4 reguły). Zapisane
     * sekwencjami ucieczki, bo niewidoczne literały łatwo zgubić przy edycji. U+0009–U+000D jako {@code \t \n} itd.:
     * kompilator Javy rozwija sekwencje Unicode przed analizą kodu, więc ta dla LF albo CR złamałaby literał.
     */
    static final String TRIM_CHARS = "\t\n\u000b\f\r"
            + " \u0085  "
            + "           "
            + "    　"
            + "﻿";

    private static final BitSet TRIM = new BitSet(0x10000);

    static {
        TRIM_CHARS.chars().forEach(TRIM::set);
    }

    private TextNormalizer() {
    }

    /**
     * Zwraca tekst znormalizowany: kontrola surogatów, końce wierszy LF, NFC, obcięcie znaków białych na brzegach.
     *
     * @throws TextNormalizationException {@code UNPAIRED_SURROGATE} albo {@code EMPTY_AFTER_NORMALIZATION}
     */
    public static String normalize(String text) {
        if (text == null) {
            throw new TextNormalizationException(TextNormalizationException.Code.EMPTY_AFTER_NORMALIZATION,
                    "tekst jest pusty po normalizacji");
        }
        checkSurrogates(text);
        String lf = text.replace("\r\n", "\n").replace('\r', '\n');
        String nfc = Normalizer.normalize(lf, Normalizer.Form.NFC);
        int start = 0;
        int end = nfc.length();
        while (start < end && TRIM.get(nfc.charAt(start))) {
            start++;
        }
        while (end > start && TRIM.get(nfc.charAt(end - 1))) {
            end--;
        }
        if (start == end) {
            throw new TextNormalizationException(TextNormalizationException.Code.EMPTY_AFTER_NORMALIZATION,
                    "tekst jest pusty po normalizacji");
        }
        return nfc.substring(start, end);
    }

    /** Krok 1: każdy surogat musi być częścią poprawnej pary (wysoki, potem niski). */
    private static void checkSurrogates(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(c)) {
                throw new TextNormalizationException(TextNormalizationException.Code.UNPAIRED_SURROGATE,
                        "tekst zawiera osierocony surogat UTF-16 na pozycji " + i);
            }
        }
    }
}
