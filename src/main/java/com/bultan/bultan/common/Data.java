package com.bultan.bultan.common;

/** Every success body is wrapped as { "data": ... } to match the frontend contract. */
public record Data<T>(T data) {
	public static <T> Data<T> of(T value) { return new Data<>(value); }
}
