package com.bultan.bultan.auth;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.bultan.bultan.user.Role;
import com.bultan.bultan.user.UserEntity;

/** The signed-in user kept in the session. Never holds the password hash. */
public record AuthUser(Long id, String name, String email, Role role, boolean mustChangePassword)
		implements UserDetails, Serializable {

	public static AuthUser of(UserEntity u) {
		return new AuthUser(u.id, u.name, u.email, u.role, u.mustChangePassword);
	}

	@Override public Collection<? extends GrantedAuthority> getAuthorities() { return List.of(new SimpleGrantedAuthority("ROLE_" + role.name())); }
	@Override public String getPassword() { return null; }
	@Override public String getUsername() { return email; }
}
