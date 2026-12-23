package com.bultan.bultan.content;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProjectRepository extends JpaRepository<ProjectEntity, Long> {

	@Query("select p from ProjectEntity p order by p.createdAt desc, p.id desc")
	List<ProjectEntity> newestFirst();

	@Query("select p from ProjectEntity p where p.active = true order by p.createdAt desc, p.id desc")
	List<ProjectEntity> activeNewestFirst();
}
