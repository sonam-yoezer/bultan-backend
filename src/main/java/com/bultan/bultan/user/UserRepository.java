package com.bultan.bultan.user;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

	@Query("select u from UserEntity u where lower(u.email) = lower(:email)")
	Optional<UserEntity> findByEmail(@Param("email") String email);

	@Query("select count(u) > 0 from UserEntity u where lower(u.email) = lower(:email)")
	boolean emailExists(@Param("email") String email);

	@Query("""
			select u from UserEntity u
			where u.role in :roles
			  and (:q = '' or lower(u.name) like lower(concat('%', :q, '%')) or lower(u.email) like lower(concat('%', :q, '%')))
			order by u.createdAt desc, u.id desc
			""")
	List<UserEntity> search(@Param("roles") List<Role> roles, @Param("q") String q);
}
