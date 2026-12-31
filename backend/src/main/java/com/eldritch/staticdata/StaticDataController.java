package com.eldritch.staticdata;

import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

@RestController
@RequestMapping("/api/static")
public class StaticDataController {

    @Autowired
    private StaticDataService staticDataService;

    @GetMapping("/data")
    public ResponseEntity<?> data(@RequestParam(name = "lang", required = false) String lang, HttpSession session) {
        Locale locale;
        if (lang != null && !lang.isBlank()) {
            locale = Locale.forLanguageTag(lang.trim());
        } else {
            locale = session != null && session.getAttribute("locale") instanceof Locale loc ? loc : Locale.ENGLISH;
        }
        return ResponseEntity.ok(staticDataService.getAllStaticData(locale));
    }
}
