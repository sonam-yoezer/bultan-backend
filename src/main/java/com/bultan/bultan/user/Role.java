package com.bultan.bultan.user;

public enum Role {
	ADMIN, STAFF, CLIENT;

	/** The frontend uses lower-case role names. */
	public String json() { return name().toLowerCase(); }
}
