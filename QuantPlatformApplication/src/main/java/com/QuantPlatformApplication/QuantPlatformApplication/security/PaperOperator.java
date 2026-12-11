package com.QuantPlatformApplication.QuantPlatformApplication.security;

import com.QuantPlatformApplication.QuantPlatformApplication.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class PaperOperator {
    private final UserRepository users;
    private final boolean local;

    public PaperOperator(UserRepository users, @Value("${quantedge.paper.local-operator:false}") boolean enabled,
                         @Value("${server.address:}") String address) {
        this.users = users;
        local = enabled && "127.0.0.1".equals(address);
    }

    public void require(Authentication auth) {
        boolean allowed = auth != null && (auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))
            || (local && users.findFirstByIdGreaterThanOrderByIdAsc(0L)
                .map(user -> user.getEmail().equals(auth.getName())).orElse(false)));
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the paper workspace operator can change controls");
    }
}
