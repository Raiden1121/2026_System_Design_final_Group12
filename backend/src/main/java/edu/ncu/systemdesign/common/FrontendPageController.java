package edu.ncu.systemdesign.common;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class FrontendPageController {
    @GetMapping("/login")
    public String login() {
        return "forward:/index.html";
    }
}
