package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;
import com.kholodilin.repogrowth.identity.util.MockCredentialAuthenticator;

@RequiredArgsConstructor
@Component
public class MockAuthenticationProvider implements AuthenticationProvider {

  private final AuthProvider provider;
  private final MockUserCatalog catalog;
  private final UserAccountService users;

  @Override
  public Authentication authenticate(Authentication authentication) throws AuthenticationException {
    if (provider != AuthProvider.MOCK) {
      return null;
    }
    return MockCredentialAuthenticator.authenticate(authentication, catalog, users);
  }

  @Override
  public boolean supports(Class<?> authentication) {
    return provider == AuthProvider.MOCK
        && UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
  }
}
