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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProfileManagementTests {
    private static final String BODY = """
            {"fullName":" Updated Customer ","phone":" +84 901 234 567 ","address":" New address "}
            """;
    private MockMvc mvc;
    private UserRepository users;
    private Map<String, AuthToken> sessions;

    @BeforeEach void setup() {
        sessions = Map.of("customer",session(42L,UserRole.CUSTOMER,true,false),
                "admin",session(7L,UserRole.ADMIN,true,false),
                "inactive",session(43L,UserRole.CUSTOMER,false,false),
                "expired",session(44L,UserRole.CUSTOMER,true,true));
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        when(tokens.findByToken(anyString())).thenAnswer(invocation -> Optional.ofNullable(sessions.get(invocation.getArgument(0))));
        users = mock(UserRepository.class);
        when(users.updateContactDetails(anyLong(),anyString(),nullable(String.class),nullable(String.class))).thenAnswer(invocation -> {
            User user = sessions.values().stream().map(AuthToken::getUser)
                    .filter(value -> value.getUserId().equals(invocation.getArgument(0))).findFirst().orElseThrow();
            user.setFullName(invocation.getArgument(1)); user.setPhone(invocation.getArgument(2)); user.setAddress(invocation.getArgument(3));
            return 1;
        });
        when(users.findById(anyLong())).thenAnswer(invocation -> sessions.values().stream().map(AuthToken::getUser)
                .filter(value -> value.getUserId().equals(invocation.getArgument(0))).findFirst());
        AuthService service = new AuthService(users,tokens,mock(PasswordEncoder.class));
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(service)).setControllerAdvice(new AuthExceptionHandler()).build();
    }

    @ParameterizedTest @MethodSource("denials")
    void unauthorizedRequestsCannotWriteContactDetails(String header,int expected) throws Exception {
        MockHttpServletRequestBuilder request = put("/api/auth/me");
        if (header != null) request.header("Authorization",header);
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().is(expected));
        verifyNoInteractions(users);
    }

    @ParameterizedTest @ValueSource(strings={"customer","admin"})
    void updatesOnlyAuthenticatedUsersContactFieldsAndReturnsSafeProfile(String token) throws Exception {
        User user = sessions.get(token).getUser();
        UserRole originalRole = user.getRole();
        String forged = BODY.replace("\"fullName\"","\"userId\":9999,\"email\":\"other@example.test\",\"role\":\"ADMIN\",\"active\":false,\"passwordHash\":\"forged\",\"fullName\"");
        mvc.perform(put("/api/auth/me").header("Authorization","Bearer "+token)
                        .contentType(MediaType.APPLICATION_JSON).content(forged))
                .andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(user.getUserId()))
                .andExpect(jsonPath("$.fullName").value("Updated Customer"))
                .andExpect(jsonPath("$.phone").value("+84 901 234 567"))
                .andExpect(jsonPath("$.address").value("New address"))
                .andExpect(jsonPath("$.email").value("original@example.test"))
                .andExpect(jsonPath("$.role").value(originalRole.name()))
                .andExpect(jsonPath("$.passwordHash").doesNotExist()).andExpect(jsonPath("$.token").doesNotExist());
        verify(users).updateContactDetails(user.getUserId(),"Updated Customer","+84 901 234 567","New address");
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token))
                .andExpect(jsonPath("$.fullName").value("Updated Customer"));
        org.junit.jupiter.api.Assertions.assertEquals("original-hash",user.getPasswordHash());
        org.junit.jupiter.api.Assertions.assertTrue(user.isActive());
    }

    @ParameterizedTest @MethodSource("invalidBodies")
    void invalidFieldsAreReportedWithoutChangingTheProfile(String body,String field) throws Exception {
        mvc.perform(put("/api/auth/me").header("Authorization","Bearer customer")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors."+field).isNotEmpty());
        verifyNoInteractions(users);
    }

    @ParameterizedTest @ValueSource(strings={"{\"fullName\":\"Customer\"}","{\"fullName\":\"Customer\",\"phone\":\"   \",\"address\":\"   \"}"})
    void contactDetailsCanBeCleared(String body) throws Exception {
        mvc.perform(put("/api/auth/me").header("Authorization","Bearer customer")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Customer"));
        verify(users).updateContactDetails(42L,"Customer",null,null);
    }

    @Test void accountDisabledDuringTheRequestCannotBeUpdated() throws Exception {
        doReturn(0).when(users).updateContactDetails(anyLong(),anyString(),anyString(),anyString());
        mvc.perform(put("/api/auth/me").header("Authorization","Bearer customer")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
        verify(users,never()).findById(anyLong());
    }

    private static Stream<Arguments> denials() {
        return Stream.of(Arguments.of(null,401),Arguments.of("",401),Arguments.of("Basic bad",401),
                Arguments.of("Bearer unknown",401),Arguments.of("Bearer expired",401),Arguments.of("Bearer inactive",403));
    }
    private static Stream<Arguments> invalidBodies() {
        return Stream.of(Arguments.of("{}","fullName"),Arguments.of("{\"fullName\":\"   \"}","fullName"),
                Arguments.of("{\"fullName\":null}","fullName"),Arguments.of("{\"fullName\":\""+"x".repeat(256)+"\"}","fullName"),
                Arguments.of("{\"fullName\":\"Customer\",\"phone\":\"abc\"}","phone"),
                Arguments.of("{\"fullName\":\"Customer\",\"phone\":\"123\"}","phone"),
                Arguments.of("{\"fullName\":\"Customer\",\"phone\":\""+"1".repeat(31)+"\"}","phone"),
                Arguments.of("{\"fullName\":\"Customer\",\"address\":\""+"x".repeat(256)+"\"}","address"));
    }
    private static AuthToken session(Long id,UserRole role,boolean active,boolean expired) {
        User user = new User(); ReflectionTestUtils.setField(user,"userId",id);
        user.setFullName("Original Customer"); user.setEmail("original@example.test"); user.setPasswordHash("original-hash");
        user.setRole(role); user.setActive(active); user.setPhone("0900000000"); user.setAddress("Original address");
        AuthToken token = new AuthToken(); token.setUser(user); token.setExpiresAt(LocalDateTime.now().plusHours(expired ? -1 : 1)); return token;
    }
}
