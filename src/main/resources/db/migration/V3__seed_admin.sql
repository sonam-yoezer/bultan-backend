-- First administrator, created directly in the database (clients self-register, staff are added by an admin).
-- The password is a one-time value: the admin is forced to change it at first sign-in.
-- Its plain text is in INITIAL_ADMIN.md (git-ignored); only the bcrypt hash is stored here.
INSERT INTO app_user (name, email, password_hash, role, must_change_password)
VALUES ('Administrator', 'admin@builtan.com.au', '$2y$10$DdV6PRuNVExtCqhOiQ6fZun6/MRMvoFQuvUa3eTL82.SDieO4FMba', 'ADMIN', TRUE);
