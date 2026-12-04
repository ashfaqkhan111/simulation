package com.simulation.simulation_backend.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

@Component
public class PasswordGenerator {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "!#$%&*?";
    private static final String ALL = UPPER + LOWER + DIGITS + SYMBOLS;

    private final SecureRandom secureRandom = new SecureRandom();

    public String generateStrongPassword() {
        return generateStrongPassword(14);
    }

    public String generateStrongPassword(int length) {
        int effectiveLength = Math.max(length, 12);
        char[] chars = new char[effectiveLength];

        // Guarantee complexity across all character classes
        chars[0] = randomChar(UPPER);
        chars[1] = randomChar(UPPER);
        chars[2] = randomChar(LOWER);
        chars[3] = randomChar(LOWER);
        chars[4] = randomChar(DIGITS);
        chars[5] = randomChar(DIGITS);
        chars[6] = randomChar(SYMBOLS);
        chars[7] = randomChar(SYMBOLS);

        for (int i = 8; i < effectiveLength; i++) {
            chars[i] = randomChar(ALL);
        }

        // Fisher-Yates shuffle
        for (int i = effectiveLength - 1; i > 0; i--) {
            int j = secureRandom.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }

        return new String(chars);
    }

    private char randomChar(String alphabet) {
        return alphabet.charAt(secureRandom.nextInt(alphabet.length()));
    }
}
