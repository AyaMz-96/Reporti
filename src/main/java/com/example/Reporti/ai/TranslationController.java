package com.example.Reporti.ai;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public, like the report list itself: anyone who can read a report can ask for its translation.
 * Results are cached per report and language, and uncached requests are rate limited per visitor.
 */
@RestController
@RequestMapping("/api")
public class TranslationController {

    private final TranslationService translations;

    public TranslationController(TranslationService translations) {
        this.translations = translations;
    }

    /** lang: en, fr or ar (the language of the reader's interface). */
    @GetMapping("/reports/{reportId}/translation")
    public TranslationService.TranslationResult translation(@PathVariable Long reportId,
                                                            @RequestParam String lang,
                                                            HttpServletRequest request) {
        return translations.translate(reportId, lang, request.getRemoteAddr());
    }
}
