package com.bultan.bultan.user;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.bultan.bultan.auth.AuthUser;
import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.common.Data;
import com.bultan.bultan.user.UserDtos.CreateStaffRequest;
import com.bultan.bultan.user.UserDtos.CreatedStaff;
import com.bultan.bultan.user.UserDtos.StatusRequest;
import com.bultan.bultan.user.UserDtos.UpdateProfileRequest;
import com.bultan.bultan.user.UserDtos.UpdateStaffRequest;
import com.bultan.bultan.user.UserDtos.UserView;

public final class UserControllers {
	private UserControllers() {}

	static AuthUser me() {
		Authentication a = SecurityContextHolder.getContext().getAuthentication();
		if (a != null && a.getPrincipal() instanceof AuthUser u) return u;
		throw new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in to continue.");
	}

	/** Admin user management. Staff can be added and edited; client details are read-only here. */
	@RestController
	@RequestMapping("/admin/users")
	public static class AdminUsers {
		private final UserService service;

		public AdminUsers(UserService service) {
			this.service = service;
		}

		/** ?role=staff|client (default: both), ?q= searches name and email. */
		@GetMapping
		public Data<List<UserView>> list(@RequestParam(required = false) String role, @RequestParam(required = false) String q) {
			List<Role> roles = switch (role == null ? "" : role.toLowerCase()) {
				case "staff" -> List.of(Role.STAFF);
				case "client" -> List.of(Role.CLIENT);
				case "admin" -> List.of(Role.ADMIN);
				default -> List.of(Role.STAFF, Role.CLIENT);
			};
			return Data.of(service.search(roles, q).stream().map(UserService::full).toList());
		}

		@GetMapping("/{id}")
		public Data<UserView> get(@PathVariable Long id) {
			return Data.of(UserService.full(service.get(id)));
		}

		@PostMapping("/staff")
		@ResponseStatus(HttpStatus.CREATED)
		public Data<CreatedStaff> createStaff(@Valid @RequestBody CreateStaffRequest body) {
			return Data.of(service.createStaff(body, me()));
		}

		@PatchMapping("/{id}")
		public Data<UserView> update(@PathVariable Long id, @Valid @RequestBody UpdateStaffRequest body) {
			return Data.of(UserService.full(service.updateStaff(id, body)));
		}

		@PatchMapping("/{id}/status")
		public Data<UserView> status(@PathVariable Long id, @Valid @RequestBody StatusRequest body) {
			return Data.of(UserService.full(service.setStatus(id, body.status(), me())));
		}

		@PostMapping("/{id}/reset-password")
		public Data<Map<String, Boolean>> reset(@PathVariable Long id) {
			return Data.of(Map.of("emailSent", service.resetStaffPassword(id)));
		}
	}

	/** The signed-in user's own profile (every role). */
	@RestController
	@RequestMapping("/me")
	public static class Me {
		private final UserService service;

		public Me(UserService service) {
			this.service = service;
		}

		@GetMapping
		public Data<UserView> get() {
			return Data.of(UserService.full(service.get(me().id())));
		}

		@PatchMapping
		public Data<UserView> update(@Valid @RequestBody UpdateProfileRequest body) {
			return Data.of(UserService.full(service.updateProfile(me(), body)));
		}
	}

	/** Staff (and admins) browsing clients. Contact details a client has hidden are blanked for staff. */
	@RestController
	@RequestMapping("/staff/clients")
	public static class StaffClients {
		private final UserService service;

		public StaffClients(UserService service) {
			this.service = service;
		}

		@GetMapping
		public Data<List<UserView>> list(@RequestParam(required = false) String q) {
			return Data.of(service.search(List.of(Role.CLIENT), q).stream().map(this::view).toList());
		}

		@GetMapping("/{id}")
		public Data<UserView> get(@PathVariable Long id) {
			UserEntity u = service.get(id);
			if (u.role != Role.CLIENT) throw ApiException.notFound("That client wasn’t found.");
			return Data.of(view(u));
		}

		private UserView view(UserEntity u) {
			return me().role() == Role.ADMIN ? UserService.full(u) : UserService.forStaff(u);
		}
	}
}
