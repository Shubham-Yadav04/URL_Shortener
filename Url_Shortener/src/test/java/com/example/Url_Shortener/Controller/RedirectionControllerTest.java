package com.example.Url_Shortener.Controller;

import com.example.Url_Shortener.DTO.RedisMappingDTO;
import com.example.Url_Shortener.Services.MappingService;
import com.example.Url_Shortener.Services.RedirectProducer;
import com.example.Url_Shortener.Services.RequestService;
import com.example.Url_Shortener.Services.UniqueViewService;
import com.example.Url_Shortener.Services.VisitorCookieService;
import com.example.Url_Shortener.Services.JwtService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.HyperLogLogOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.lang.reflect.Field;

class RedirectionControllerTest {

    private static final String DESTINATION = "https://example.com/landing";

    private MappingService mappingService;
    private HyperLogLogOperations<String, String> hyperLogLog;
    private MockMvc mockMvc;
    private JwtService jwtService;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        mappingService = mock(MappingService.class);
        RequestService requestService = mock(RequestService.class);
        when(requestService.resolveCountry(any())).thenReturn("Unknown");
        when(requestService.resolveDeviceType(any())).thenReturn("Unknown");

        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        hyperLogLog = mock(HyperLogLogOperations.class);
        when(redisTemplate.opsForHyperLogLog()).thenReturn(hyperLogLog);
        UniqueViewService uniqueViewService = new UniqueViewService(redisTemplate);
        jwtService = createJwtService();
        VisitorCookieService visitorCookieService =
                new VisitorCookieService("visitor_id", 86400, true, "Lax", "/", jwtService);

        RedisMappingDTO details = RedisMappingDTO.builder()
                .mappingId(73L)
                .longUrl(DESTINATION)
                .active(true)
                .build();
        when(mappingService.getRedirectDetails("short-code")).thenReturn(details);
        when(mappingService.isAvailableForRedirect(details)).thenReturn(true);

        RedirectionController controller = new RedirectionController(
                mappingService,
                mock(RedirectProducer.class),
                requestService,
                uniqueViewService,
                visitorCookieService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void redirectsAndReusesCookieIdentityThenCountsNewIdentityAfterCookieRemoval() throws Exception {
        String firstCookie = mockMvc.perform(get("/r/short-code"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(DESTINATION))
                .andExpect(header().string("Set-Cookie",
                        org.hamcrest.Matchers.containsString("HttpOnly")))
                .andReturn()
                .getResponse()
                .getHeader("Set-Cookie");
        String firstVisitorToken = cookieValue(firstCookie);
        String firstVisitorId = jwtService.extractVisitorId(firstVisitorToken);

        mockMvc.perform(get("/r/short-code")
                        .cookie(new Cookie("visitor_id", firstVisitorToken)))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(DESTINATION));

        String secondCookie = mockMvc.perform(get("/r/short-code"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(DESTINATION))
                .andReturn()
                .getResponse()
                .getHeader("Set-Cookie");
        String secondVisitorId = jwtService.extractVisitorId(cookieValue(secondCookie));

        assertNotEquals(firstVisitorId, secondVisitorId);
        verify(hyperLogLog).add("analytics:unique:link:73", secondVisitorId);
        verify(hyperLogLog, times(2)).add("analytics:unique:link:73", firstVisitorId);
        verify(mappingService, times(3)).getRedirectDetails("short-code");
    }

    @Test
    void forgedVisitorCookieIsReplacedAndExcludedFromUniqueCount() throws Exception {
        mockMvc.perform(get("/r/short-code")
                        .cookie(new Cookie("visitor_id", "A".repeat(43))))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(DESTINATION))
                .andExpect(header().string("Set-Cookie",
                        org.hamcrest.Matchers.containsString("visitor_id=")));

        verify(hyperLogLog, never()).add(eq("analytics:unique:link:73"), anyString());
    }

    @Test
    void redisWriteFailureDoesNotChangeRedirectDestinationOrStatus() throws Exception {
        when(hyperLogLog.add(eq("analytics:unique:link:73"), anyString()))
                .thenThrow(new DataAccessResourceFailureException("unavailable"));

        mockMvc.perform(get("/r/short-code"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(DESTINATION))
                .andExpect(header().string("Set-Cookie",
                        org.hamcrest.Matchers.containsString("visitor_id=")));
    }

    private String cookieValue(String setCookieHeader) {
        assertNotNull(setCookieHeader);
        return setCookieHeader.substring("visitor_id=".length(), setCookieHeader.indexOf(';'));
    }

    private static JwtService createJwtService() {
        JwtService service = new JwtService();
        try {
            Field secret = JwtService.class.getDeclaredField("secret");
            secret.setAccessible(true);
            secret.set(service, "unit-test-secret-with-more-than-32-bytes");
            Field visitorSecret = JwtService.class.getDeclaredField("visitorCookieSecret");
            visitorSecret.setAccessible(true);
            visitorSecret.set(service, "unit-test-visitor-secret-more-than-32-bytes");
            return service;
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
