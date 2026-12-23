package com.bultan.bultan.auth;

import java.security.SecureRandom;

import com.bultan.bultan.common.ApiException;

public final class PasswordPolicy {
	private static final SecureRandom RANDOM = new SecureRandom();
	// No 0/O/1/l/I so a temporary password can be read from an email without mistakes.
	private static final String ALPHABET = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

	private PasswordPolicy() {}

	public static void check(String password) {
		boolean ok = password != null && password.length() >= 10 && password.length() <= 100
				&& password.chars().anyMatch(Character::isLetter) && password.chars().anyMatch(Character::isDigit);
		if (!ok) throw ApiException.badRequest("Use at least 10 characters, with at least one letter and one number.");
	}

	/** A random temporary password that always satisfies the policy. */
	public static String temporary() {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 12; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		sb.setCharAt(RANDOM.nextInt(6), "23456789".charAt(RANDOM.nextInt(8)));
		sb.setCharAt(6 + RANDOM.nextInt(6), "abcdefghijkmnpqrstuvwxyz".charAt(RANDOM.nextInt(24)));
		return sb.toString();
	}
}
