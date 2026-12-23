package com.bultan.bultan.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import com.bultan.bultan.config.AppProperties;

@Service
public class MailService {
	private static final Logger log = LoggerFactory.getLogger(MailService.class);

	private final JavaMailSender sender;
	private final AppProperties props;

	public MailService(JavaMailSender sender, AppProperties props) {
		this.sender = sender;
		this.props = props;
	}

	/** Emails a new staff member their temporary password. Returns false (and logs) if it couldn't be sent. */
	public boolean sendStaffPassword(String to, String name, String temporaryPassword, boolean reset) {
		String subject = reset ? "Your Builtan Home password has been reset" : "Welcome to Builtan Home";
		String text = """
				Hi %s,

				%s

				Sign in here: %s/login
				Email: %s
				Temporary password: %s

				You will be asked to choose your own password straight after you sign in.
				This temporary password only works until you do that, so please don't share it.

				If you weren't expecting this email, you can ignore it and let the administrator know.
				""".formatted(
				name,
				reset ? "An administrator has reset your password." : "An administrator has created a staff account for you.",
				props.siteUrl(), to, temporaryPassword);
		return send(to, subject, text);
	}

	private boolean send(String to, String subject, String text) {
		try {
			SimpleMailMessage message = new SimpleMailMessage();
			message.setFrom(props.mail().from());
			message.setTo(to);
			message.setSubject(subject);
			message.setText(text);
			sender.send(message);
			return true;
		} catch (Exception e) {
			log.error("Could not send email to {}: {}", to, e.toString());
			return false;
		}
	}
}
