package com.example.ecommerce;

import com.example.ecommerce.controller.*;
import com.example.ecommerce.dto.UserBehaviorEvent;
import com.example.ecommerce.entity.*;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EventValidationTests {
    private MockMvc mvc;
    private EventOutboxService outbox;
    private ProductRepository products;
    @BeforeEach void setup() {
        outbox = mock(EventOutboxService.class); products = mock(ProductRepository.class);
        AuthService auth = mock(AuthService.class);
        User user = new User(); ReflectionTestUtils.setField(user,"userId",42L);
        when(auth.authenticate("Bearer test")).thenReturn(user);
        when(products.findByProductIdAndActiveTrue(1L)).thenReturn(Optional.of(new Product()));
        when(outbox.enqueue(any())).thenReturn("e026f65e-93fb-4d54-92a2-cd5b4c1c93de");
        mvc = MockMvcBuilders.standaloneSetup(new EventController(outbox,auth,products))
                .setControllerAdvice(new ProductExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(JsonMapper.builder()
                        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).build())).build();
    }
    @ParameterizedTest @ValueSource(strings={
            "{\"productId\":1,\"eventType\":\"PURCHASE\",\"quantity\":1}",
            "{\"productId\":1,\"eventType\":\"ORDER_CANCELLED\",\"quantity\":1}",
            "{\"productId\":1,\"eventType\":\"VIEW\",\"quantity\":1.9}",
            "{\"productId\":1.9,\"eventType\":\"VIEW\",\"quantity\":1}",
            "{\"productId\":0,\"eventType\":\"VIEW\",\"quantity\":1}",
            "{\"productId\":1,\"eventType\":\"VIEW\",\"quantity\":0}",
            "{\"productId\":1,\"eventType\":\"VIEW\"}",
            "{\"productId\":1,\"eventType\":\"VIEW\",\"quantity\":1,\"eventId\":\"invalid\"}"
    }) void invalidEventsNeverReachTheOutbox(String body) throws Exception {
        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(products,outbox);
    }
    @Test void authenticatedIdentityOverridesForgedUserIdAndGuestsRemainAnonymous() throws Exception {
        String body="{\"userId\":9999,\"productId\":1,\"eventType\":\"VIEW\",\"quantity\":1}";
        mvc.perform(post("/api/events").header("Authorization","Bearer test").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isAccepted());
        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isAccepted());
        var captured = ArgumentCaptor.forClass(UserBehaviorEvent.class);
        verify(outbox,times(2)).enqueue(captured.capture());
        assertEquals(42L,captured.getAllValues().get(0).userId()); assertNull(captured.getAllValues().get(1).userId());
    }
    @ParameterizedTest @ValueSource(strings={"VIEW","ADD_TO_CART","REMOVE_FROM_CART"})
    void browserEventsAreAccepted(String type) throws Exception {
        mvc.perform(post("/api/events").header("Authorization","Bearer test").contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":1,\"eventType\":\""+type+"\",\"quantity\":1}")).andExpect(status().isAccepted());
        var captured = ArgumentCaptor.forClass(UserBehaviorEvent.class);
        verify(outbox).enqueue(captured.capture());
        assertEquals(type,captured.getValue().eventType());
    }
    @Test void unknownProductsAreRejected() throws Exception {
        mvc.perform(post("/api/events").contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":2,\"eventType\":\"VIEW\",\"quantity\":1}")).andExpect(status().isNotFound());
        verifyNoInteractions(outbox);
    }
}
