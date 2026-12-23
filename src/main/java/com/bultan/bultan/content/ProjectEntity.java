package com.bultan.bultan.content;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "project")
public class ProjectEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	public Long id;

	public String title;
	public String category;

	@Column(name = "photo_url")
	public String photoUrl;

	@Column(name = "photo_alt")
	public String photoAlt = "";

	public boolean active = true;

	@Column(name = "created_at")
	public OffsetDateTime createdAt = OffsetDateTime.now();

	@Column(name = "updated_at")
	public OffsetDateTime updatedAt = OffsetDateTime.now();
}
