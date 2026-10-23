package com.personal_dashboard.backend.service;

import com.personal_dashboard.backend.model.AuthToken;
import com.personal_dashboard.backend.repository.AuthTokenRepository;
import com.personal_dashboard.backend.repository.PasscodeRepository;
import com.personal_dashboard.backend.repository.UserAccountRepository;
import com.personal_dashboard.backend.model.Passcode;
import com.personal_dashboard.backend.model.UserAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * The token cache sits on the auth path of every request, so the properties that matter
 * are the security ones: a cached token is never honoured past its own expiry, and a
 * failed lookup is never cached.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTokenCacheTest {

    @Mock private PasscodeRepository passcodeRepository;
    @Mock private AuthTokenRepository authTokenRepository;
    @Mock private UserAccountRepository userAccountRepository;

    @InjectMocks private AuthService authService;

    private static AuthToken token(String value, Instant expiresAt) {
        return AuthToken.builder().token(value).userId("harry").expiresAt(expiresAt).build();
    }

    @Test
    void validTokenIsLookedUpOnceThenServedFromCache() {
        when(authTokenRepository.findByToken("t1"))
                .thenReturn(Optional.of(token("t1", Instant.now().plusSeconds(3600))));

        for (int i = 0; i < 5; i++) {
            assertEquals("harry", authService.validateToken("t1").orElseThrow().getUserId());
        }
        verify(authTokenRepository, times(1)).findByToken("t1");
    }

    @Test
    void unknownTokenIsNeverCached() {
        when(authTokenRepository.findByToken("nope")).thenReturn(Optional.empty());

        assertTrue(authService.validateToken("nope").isEmpty());
        assertTrue(authService.validateToken("nope").isEmpty());
        verify(authTokenRepository, times(2)).findByToken("nope");
    }

    @Test
    void expiredTokenIsRejectedAndNotCached() {
        when(authTokenRepository.findByToken("old"))
                .thenReturn(Optional.of(token("old", Instant.now().minusSeconds(1))));

        assertTrue(authService.validateToken("old").isEmpty());
        assertTrue(authService.validateToken("old").isEmpty());
        verify(authTokenRepository, times(2)).findByToken("old");
    }

    @Test
    void cachedTokenIsNotHonouredPastItsOwnExpiry() throws InterruptedException {
        // Expires well inside the cache TTL — the cache must cap itself at the token's expiry.
        when(authTokenRepository.findByToken("short"))
                .thenReturn(Optional.of(token("short", Instant.now().plusMillis(150))));

        assertTrue(authService.validateToken("short").isPresent());
        Thread.sleep(250);
        assertTrue(authService.validateToken("short").isEmpty());
        verify(authTokenRepository, times(2)).findByToken("short");
    }

    @Test
    void loginSetsTokenExpiryToAtLeastOneMonth() {
        String passcode = "secret123";
        String hash = AuthService.hashPasscode(passcode);
        Passcode pc = Passcode.builder().id("p1").userId("harry").hash(hash).build();
        when(passcodeRepository.findByUserId("harry")).thenReturn(List.of(pc));
        when(userAccountRepository.existsById("harry")).thenReturn(true);

        Instant before = Instant.now().plus(Duration.ofDays(30)).minusSeconds(5);
        Optional<String> tokenOpt = authService.login("harry", passcode);
        Instant after = Instant.now().plus(Duration.ofDays(30)).plusSeconds(5);

        assertTrue(tokenOpt.isPresent());
        ArgumentCaptor<AuthToken> captor = ArgumentCaptor.forClass(AuthToken.class);
        verify(authTokenRepository).save(captor.capture());
        AuthToken saved = captor.getValue();
        assertEquals("harry", saved.getUserId());
        assertTrue(saved.getExpiresAt().isAfter(before) && saved.getExpiresAt().isBefore(after),
                "Token expiry should be 30 days from now");
    }

    @Test
    void signupSetsTokenExpiryToAtLeastOneMonth() {
        when(userAccountRepository.existsById("newuser")).thenReturn(false);

        Instant before = Instant.now().plus(Duration.ofDays(30)).minusSeconds(5);
        Optional<String> tokenOpt = authService.signup("newuser", "New User", "secret123");
        Instant after = Instant.now().plus(Duration.ofDays(30)).plusSeconds(5);

        assertTrue(tokenOpt.isPresent());
        ArgumentCaptor<AuthToken> captor = ArgumentCaptor.forClass(AuthToken.class);
        verify(authTokenRepository).save(captor.capture());
        AuthToken saved = captor.getValue();
        assertEquals("newuser", saved.getUserId());
        assertTrue(saved.getExpiresAt().isAfter(before) && saved.getExpiresAt().isBefore(after),
                "Token expiry should be 30 days from now");
    }

    @Test
    void extendExistingActiveTokensUpdatesActiveTokensToThirtyDays() {
        Instant now = Instant.now();
        AuthToken activeToken = AuthToken.builder()
                .token("active")
                .userId("harry")
                .expiresAt(now.plus(Duration.ofDays(5)))
                .build();
        AuthToken expiredToken = AuthToken.builder()
                .token("expired")
                .userId("harry")
                .expiresAt(now.minusSeconds(100))
                .build();
        AuthToken alreadyExtended = AuthToken.builder()
                .token("far")
                .userId("harry")
                .expiresAt(now.plus(Duration.ofDays(45)))
                .build();

        when(authTokenRepository.findAll()).thenReturn(List.of(activeToken, expiredToken, alreadyExtended));

        authService.extendExistingActiveTokens();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AuthToken>> captor = ArgumentCaptor.forClass(List.class);
        verify(authTokenRepository).saveAll(captor.capture());

        List<AuthToken> savedList = captor.getValue();
        assertEquals(1, savedList.size());
        assertEquals("active", savedList.get(0).getToken());
        assertTrue(savedList.get(0).getExpiresAt().isAfter(now.plus(Duration.ofDays(29))),
                "Active token should be extended to target 30-day expiry");
    }
}
