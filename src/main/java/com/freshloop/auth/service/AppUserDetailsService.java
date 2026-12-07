package com.freshloop.auth.service;

import com.freshloop.auth.repository.AppUserRepository;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AppUserDetailsService implements UserDetailsService {
    private final AppUserRepository appUserRepository;

    @Override public UserDetails loadUserByUsername(String username) {
        var user = appUserRepository.findByUsername(username.strip().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials."));
        return new AuthenticatedUser(user.getId(), user.getStoreId(), user.getUsername(),
                user.getPasswordHash(), user.getRole(), user.isActive(), user.getSessionVersion());
    }
}
