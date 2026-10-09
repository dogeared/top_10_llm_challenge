package dev.dogeared.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** WebSecurityConfig is @Profile("!test"), so the rest of the suite never exercises it. */
@SpringJUnitWebConfig(WebSecurityConfigTest.Config.class)
class WebSecurityConfigTest {

    @Configuration
    @EnableWebMvc
    @Import(WebSecurityConfig.class)
    static class Config {
        @Controller
        static class Stub {
            @PostMapping({"/api/thing", "/form"})
            @ResponseBody
            String ok() {
                return "ok";
            }
        }
    }

    @Autowired
    WebApplicationContext context;

    @Test
    void apiPostsNeedNoCsrfToken() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(post("/api/thing")).andExpect(status().isOk());
    }

    @Test
    void postsOutsideApiRequireACsrfToken() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(post("/form")).andExpect(status().isForbidden());
    }
}
