package com.eldritch.staticdata;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.ResourceBundle;

@Service
public class StaticDataService {

    @Cacheable(value = "staticData", key = "#locale != null ? #locale.toString() : 'en'")
    public Map<String, String> getAllStaticData(Locale locale) {
        Locale target = locale != null ? locale : Locale.ENGLISH;
        String lang = target.getLanguage();
        List<String> candidates = new ArrayList<>();
        if (lang != null && !lang.isBlank() && !"en".equalsIgnoreCase(lang)) {
            candidates.add("static_data_" + lang.toLowerCase(Locale.ROOT));
        }
        candidates.add("static_data_en");
        candidates.add("static_data");

        ClassLoader cl = StaticDataService.class.getClassLoader();
        for (String name : candidates) {
            try (InputStream in = cl.getResourceAsStream(name + ".properties")) {
                if (in == null) {
                    continue;
                }
                Properties props = new Properties();
                props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                Map<String, String> result = new HashMap<>();
                for (String key : props.stringPropertyNames()) {
                    result.put(key, props.getProperty(key));
                }
                return result;
            } catch (IOException ignored) {
                // Try the next candidate bundle.
            }
        }

        // Fallback to ResourceBundle if classpath stream lookup returned nothing.
        ResourceBundle bundle = ResourceBundle.getBundle("static_data", Locale.ENGLISH);
        Enumeration<String> keys = bundle.getKeys();
        Map<String, String> result = new HashMap<>();
        while (keys.hasMoreElements()) {
            String key = keys.nextElement();
            result.put(key, bundle.getString(key));
        }
        return result;
    }
}
