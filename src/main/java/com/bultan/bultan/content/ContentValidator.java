package com.bultan.bultan.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.user.UserService;

/** Small, strict checks for dashboard input. Each rule returns the cleaned value or throws a plain-English error. */
final class ContentValidator {
	private ContentValidator() {}

	interface Rule {
		Object apply(Object value);
	}

	private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

	static Rule text(String label, int max, boolean required) {
		return v -> {
			if (!(v instanceof String s)) throw ApiException.badRequest(label + " must be text.");
			String t = s.trim();
			if (required && t.isEmpty()) throw ApiException.badRequest(label + " can’t be empty.");
			if (t.length() > max) throw ApiException.badRequest(label + " is too long (up to " + max + " characters).");
			return t;
		};
	}

	static Rule email(String label) {
		return v -> {
			String t = (String) text(label, 190, false).apply(v);
			if (!t.isEmpty() && !EMAIL.matcher(t).matches()) throw ApiException.badRequest("Enter a valid email address for " + label.toLowerCase() + ".");
			return t;
		};
	}

	static Rule photo(String label) {
		return v -> {
			if (!(v instanceof Map<?, ?> m)) throw ApiException.badRequest(label + " must be a photo.");
			Object url = m.get("url");
			Object alt = m.get("alt");
			if (!(url instanceof String u) || u.isBlank() || u.length() > 500 || !UserService.safeUrl(u.trim())) {
				throw ApiException.badRequest(label + " has an invalid photo link.");
			}
			if (alt != null && !(alt instanceof String)) throw ApiException.badRequest(label + " description must be text.");
			String a = alt == null ? "" : ((String) alt).trim();
			if (a.length() > 200) throw ApiException.badRequest(label + " description is too long (up to 200 characters).");
			Map<String, Object> out = new LinkedHashMap<>();
			out.put("url", u.trim());
			out.put("alt", a);
			return out;
		};
	}

	static Rule bool(String label) {
		return v -> {
			if (!(v instanceof Boolean)) throw ApiException.badRequest(label + " must be on or off.");
			return v;
		};
	}

	/** A list of 0..max objects, each with the given fields. A missing "active" means active. */
	static Rule objectList(String label, int max, Map<String, Rule> fields) {
		return v -> {
			if (!(v instanceof List<?> list)) throw ApiException.badRequest(label + " must be a list.");
			if (list.size() > max) throw ApiException.badRequest(label + " can have up to " + max + " items.");
			List<Object> out = new ArrayList<>();
			for (Object item : list) {
				if (!(item instanceof Map<?, ?> m)) throw ApiException.badRequest(label + " is not in the right format.");
				Map<String, Object> clean = new LinkedHashMap<>();
				for (var f : fields.entrySet()) {
					if (!m.containsKey(f.getKey())) {
						if (f.getKey().equals("active")) { clean.put("active", true); continue; }
						throw ApiException.badRequest(label + " is missing “" + f.getKey() + "”.");
					}
					clean.put(f.getKey(), f.getValue().apply(m.get(f.getKey())));
				}
				out.add(clean);
			}
			return out;
		};
	}

	/** Validates the keys present in a patch, ignoring read-only fields. Anything unknown is rejected. */
	static Map<String, Object> clean(Map<String, Object> patch, Map<String, Rule> rules, List<String> readOnly) {
		Map<String, Object> out = new LinkedHashMap<>();
		for (var e : patch.entrySet()) {
			String key = e.getKey();
			if (key.equals("updatedAt") || readOnly.contains(key)) continue;
			Rule rule = rules.get(key);
			if (rule == null) throw ApiException.badRequest("“" + key + "” can’t be changed here.");
			if (e.getValue() == null) throw ApiException.badRequest("“" + key + "” can’t be empty.");
			out.put(key, rule.apply(e.getValue()));
		}
		return out;
	}
}
