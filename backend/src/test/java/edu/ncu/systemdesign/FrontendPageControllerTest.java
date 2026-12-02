package edu.ncu.systemdesign;

import edu.ncu.systemdesign.common.FrontendPageController;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FrontendPageControllerTest {
    @Test
    void portalReturnPathLoadsTheReactEntryPoint() throws Exception {
        MockMvcBuilders.standaloneSetup(new FrontendPageController()).build()
                .perform(get("/login?error=portal_unavailable"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }
}
