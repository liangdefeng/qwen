package com.example.datamodel.security;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.user.User;
import com.example.datamodel.user.UserRepository;

/**
 * Bridges the {@code user} aggregate to Spring Security. Defining this bean is also what switches
 * off Boot's generated in-memory password: the auto-configured {@code UserDetailsService} backs off
 * as soon as one exists.
 */
@Service
public class DatabaseUserDetailsService implements UserDetailsService {

	private final UserRepository users;

	public DatabaseUserDetailsService(UserRepository users) {
		this.users = users;
	}

	@Override
	@Transactional(readOnly = true)
	public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
		User user = this.users.findByUsername(username)
			.orElseThrow(() -> new UsernameNotFoundException("No user named '%s'".formatted(username)));
		return SecurityUser.from(user);
	}

}
