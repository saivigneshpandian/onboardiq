package com.onboardiq.web.ui;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Serves the four dashboard pages. Each page loads its data from the REST API with fetch. */
@Controller
public class PageController {

    @GetMapping("/")
    public String overview(Model model) {
        model.addAttribute("page", "overview");
        return "index";
    }

    @GetMapping("/users")
    public String users(Model model) {
        model.addAttribute("page", "users");
        return "users";
    }

    @GetMapping("/templates")
    public String templates(Model model) {
        model.addAttribute("page", "templates");
        return "templates";
    }

    @GetMapping("/logs")
    public String logs(Model model) {
        model.addAttribute("page", "logs");
        return "logs";
    }
}
