package com.example.Url_Shortener;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.visitor-cookie.jwt-secret=visitor-test-secret-at-least-thirty-two-bytes")
class UrlShortnerApplicationTests {

	@Test
	void contextLoads() {
	}

}
