package ru.urfu.marketplace.users.identity;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class AuthTestRequests {
    public static MockHttpServletRequestBuilder authPost(MockMvc mvc, String operation) throws Exception {
        var csrf = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
        return post("/api/v1/auth/" + operation).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
    }
}
