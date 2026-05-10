package com.verifybypass.server.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class IndexController {

    @GetMapping("/")
    public String index() {
        return "redirect:/admin/index.html";
    }

    @GetMapping("/admin")
    public String admin() {
        return "redirect:/admin/index.html";
    }
}
