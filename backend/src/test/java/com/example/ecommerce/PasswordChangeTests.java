package com.example.ecommerce;

import com.example.ecommerce.controller.AuthController;
import com.example.ecommerce.controller.AuthExceptionHandler;
import com.example.ecommerce.entity.*;
import com.example.ecommerce.repository.*;
import com.example.ecommerce.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PasswordChangeTests {
    private static final String URL = "/api/auth/change-password";
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private MockMvc mvc;
    private UserRepository users;
    private AuthTokenRepository tokens;
    private Map<String, AuthToken> sessions;

    @BeforeEach void setup() {
        sessions = Map.of("customer",session(42L,true,false),"inactive",session(43L,false,false),"expired",session(44L,true,true));
        tokens = mock(AuthTokenRepository.class);
        when(tokens.findByToken(anyString())).thenAnswer(invocation -> Optional.ofNullable(sessions.get(invocation.getArgument(0))));
        users = mock(UserRepository.class);
        when(users.updatePasswordHash(anyLong(),anyString())).thenReturn(1);
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(new AuthService(users,tokens,encoder)))
                .setControllerAdvice(new AuthExceptionHandler()).build();
    }

    @Test void changesPasswordAndRevokesOnlyOtherSessions() throws Exception {
        mvc.perform(request("Bearer customer","current-pass","new-password")).andExpect(status().isNoContent());
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(users).updatePasswordHash(eq(42L),hash.capture());
        assertTrue(encoder.matches("new-password",hash.getValue()));
        verify(tokens).deleteOtherSessions(42L,"customer");
    }

    @Test void wrongCurrentPasswordIsReportedOnThatField() throws Exception {
        mvc.perform(request("Bearer customer","wrong-pass","new-password")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.currentPassword").isNotEmpty());
        verifyNothingChanged();
    }

    @Test void newPasswordMustDifferFromCurrent() throws Exception {
        mvc.perform(request("Bearer customer","current-pass","current-pass")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.newPassword").isNotEmpty());
        verifyNothingChanged();
    }

    @ParameterizedTest @MethodSource("invalidBodies")
    void invalidFieldsAreReported(String body,String field) throws Exception {
        mvc.perform(post(URL).header("Authorization","Bearer customer").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors."+field).isNotEmpty());
        verifyNothingChanged();
    }

    @ParameterizedTest @MethodSource("denials")
    void unauthorizedRequestsCannotChangePassword(String header,int expected) throws Exception {
        mvc.perform(request(header,"current-pass","new-password")).andExpect(status().is(expected));
        verifyNothingChanged();
    }

    @Test void accountDisabledDuringTheRequestKeepsItsSessions() throws Exception {
        when(users.updatePasswordHash(anyLong(),anyString())).thenReturn(0);
        mvc.perform(request("Bearer customer","current-pass","new-password")).andExpect(status().isForbidden());
        verify(tokens,never()).deleteOtherSessions(anyLong(),anyString());
    }

    private void verifyNothingChanged() {
        verify(users,never()).updatePasswordHash(anyLong(),anyString());
        verify(tokens,never()).deleteOtherSessions(anyLong(),anyString());
    }
    private static MockHttpServletRequestBuilder request(String header,String current,String next) {
        MockHttpServletRequestBuilder request = post(URL).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\""+current+"\",\"newPassword\":\""+next+"\"}");
        return header == null ? request : request.header("Authorization",header);
    }
    private static Stream<Arguments> invalidBodies() {
        return Stream.of(Arguments.of("{\"newPassword\":\"new-password\"}","currentPassword"),
                Arguments.of("{\"currentPassword\":\"current-pass\"}","newPassword"),
                Arguments.of("{\"currentPassword\":\"current-pass\",\"newPassword\":\"12345\"}","newPassword"),
                Arguments.of("{\"currentPassword\":\"current-pass\",\"newPassword\":\""+"x".repeat(101)+"\"}","newPassword"));
    }
    private static Stream<Arguments> denials() {
        return Stream.of(Arguments.of(null,401),Arguments.of("Bearer unknown",401),
                Arguments.of("Bearer expired",401),Arguments.of("Bearer inactive",403));
    }
    private AuthToken session(Long id,boolean active,boolean expired) {
        User user = new User(); ReflectionTestUtils.setField(user,"userId",id);
        user.setEmail("customer@example.test"); user.setPasswordHash(encoder.encode("current-pass"));
        user.setRole(UserRole.CUSTOMER); user.setActive(active);
        AuthToken token = new AuthToken(); token.setUser(user); token.setExpiresAt(LocalDateTime.now().plusHours(expired ? -1 : 1)); return token;
    }
}
