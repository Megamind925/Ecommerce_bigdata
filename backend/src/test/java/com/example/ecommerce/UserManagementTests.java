package com.example.ecommerce;

import com.example.ecommerce.controller.AuthExceptionHandler;
import com.example.ecommerce.controller.UserManagementController;
import com.example.ecommerce.entity.*;
import com.example.ecommerce.repository.*;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.UserManagementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserManagementTests {
    private static final String LOCK = "{\"active\":false}";
    private static final String UNLOCK = "{\"active\":true}";
    private MockMvc mvc;
    private UserRepository users;
    private AuthTokenRepository tokens;
    private Map<String, AuthToken> sessions;

    @BeforeEach void setup() {
        sessions = Map.of("admin",session(7L,UserRole.ADMIN,true,false),"customer",session(42L,UserRole.CUSTOMER,true,false),
                "inactive",session(43L,UserRole.CUSTOMER,false,false),"expired",session(44L,UserRole.ADMIN,true,true));
        tokens = mock(AuthTokenRepository.class);
        when(tokens.findByToken(anyString())).thenAnswer(invocation -> Optional.ofNullable(sessions.get(invocation.getArgument(0))));
        users = mock(UserRepository.class);
        when(users.findById(anyLong())).thenAnswer(invocation -> sessions.values().stream().map(AuthToken::getUser)
                .filter(user -> user.getUserId().equals(invocation.getArgument(0))).findFirst());
        when(users.updateActive(anyLong(),anyBoolean())).thenReturn(1);
        AuthService auth = new AuthService(users,tokens,mock(PasswordEncoder.class));
        mvc = MockMvcBuilders.standaloneSetup(new UserManagementController(new UserManagementService(users,tokens,auth)))
                .setControllerAdvice(new AuthExceptionHandler()).build();
    }

    @SuppressWarnings("unchecked")
    @Test void listsUsersNewestFirstWithoutCredentials() throws Exception {
        User customer = sessions.get("customer").getUser();
        when(users.findAll(any(Specification.class),any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(customer),PageRequest.of(1,10),11));
        mvc.perform(get("/api/admin/users").param("q","nguyen").param("role","CUSTOMER").param("active","true")
                        .param("page","1").header("Authorization","Bearer admin"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].userId").value(42))
                .andExpect(jsonPath("$.content[0].email").value("user42@example.test"))
                .andExpect(jsonPath("$.content[0].role").value("CUSTOMER"))
                .andExpect(jsonPath("$.content[0].active").value(true))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(11)).andExpect(jsonPath("$.totalPages").value(2));
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(users).findAll(any(Specification.class),page.capture());
        assertEquals(1,page.getValue().getPageNumber());
        assertEquals(10,page.getValue().getPageSize());
        assertEquals("createdAt: DESC,userId: DESC",page.getValue().getSort().toString());
    }

    @ParameterizedTest @MethodSource("invalidFilters")
    void invalidFiltersAreRejected(String name,String value) throws Exception {
        mvc.perform(get("/api/admin/users").param(name,value).header("Authorization","Bearer admin"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(users);
    }

    @ParameterizedTest @MethodSource("denials")
    void onlyAdminsCanReadOrChangeUsers(String header,int expected) throws Exception {
        mvc.perform(authorized(get("/api/admin/users"),header)).andExpect(status().is(expected));
        mvc.perform(authorized(patch("/api/admin/users/42/active"),header).contentType(MediaType.APPLICATION_JSON).content(LOCK))
                .andExpect(status().is(expected));
        verify(users,never()).updateActive(anyLong(),anyBoolean());
        verify(tokens,never()).deleteAllSessions(anyLong());
    }

    @Test void lockingACustomerRevokesItsSessions() throws Exception {
        mvc.perform(setActive(42,LOCK)).andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(42));
        verify(users).updateActive(42L,false);
        verify(tokens).deleteAllSessions(42L);
    }

    @Test void unlockingKeepsNoOldSessionsToRevoke() throws Exception {
        mvc.perform(setActive(43,UNLOCK)).andExpect(status().isOk());
        verify(users).updateActive(43L,true);
        verify(tokens,never()).deleteAllSessions(anyLong());
    }

    @ParameterizedTest @ValueSource(longs={7L,44L})
    void adminAccountsCannotBeLocked(long id) throws Exception {
        mvc.perform(setActive(id,LOCK)).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").isNotEmpty());
        verify(users,never()).updateActive(anyLong(),anyBoolean());
        verify(tokens,never()).deleteAllSessions(anyLong());
    }

    @Test void unknownUserIsNotFound() throws Exception {
        mvc.perform(setActive(999,LOCK)).andExpect(status().isNotFound());
        verify(users,never()).updateActive(anyLong(),anyBoolean());
    }

    @ParameterizedTest @ValueSource(strings={"{}","{\"active\":null}"})
    void missingActiveIsRejected(String body) throws Exception {
        mvc.perform(patch("/api/admin/users/42/active").header("Authorization","Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.active").isNotEmpty());
        verify(users,never()).updateActive(anyLong(),anyBoolean());
    }

    private static MockHttpServletRequestBuilder setActive(long id,String body) {
        return patch("/api/admin/users/"+id+"/active").header("Authorization","Bearer admin")
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }
    private static MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request,String header) {
        return header == null ? request : request.header("Authorization",header);
    }
    private static Stream<Arguments> denials() {
        return Stream.of(Arguments.of(null,401),Arguments.of("Bearer unknown",401),Arguments.of("Bearer expired",401),
                Arguments.of("Bearer inactive",403),Arguments.of("Bearer customer",403));
    }
    private static Stream<Arguments> invalidFilters() {
        return Stream.of(Arguments.of("role","ROOT"),Arguments.of("page","-1"),Arguments.of("size","0"),
                Arguments.of("size","101"),Arguments.of("q","x".repeat(101)));
    }
    private static AuthToken session(Long id,UserRole role,boolean active,boolean expired) {
        User user = new User(); ReflectionTestUtils.setField(user,"userId",id);
        user.setFullName("User "+id); user.setEmail("user"+id+"@example.test"); user.setPasswordHash("secret-hash");
        user.setRole(role); user.setActive(active);
        AuthToken token = new AuthToken(); token.setUser(user); token.setExpiresAt(LocalDateTime.now().plusHours(expired ? -1 : 1)); return token;
    }
}
