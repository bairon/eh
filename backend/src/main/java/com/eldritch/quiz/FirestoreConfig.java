package com.eldritch.quiz;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;

@Configuration
@ConditionalOnProperty(name = "eldritch.quiz.firestore.enabled", havingValue = "true")
public class FirestoreConfig {

    /**
     * If true, use {@link GoogleCredentials#getApplicationDefault()} (e.g. {@code gcloud auth application-default login}
     * or {@code GOOGLE_APPLICATION_CREDENTIALS}).
     */
    @Value("${eldritch.firebase.use-adc:false}")
    private boolean useApplicationDefaultCredentials;

    /**
     * Absolute or relative path to the Firebase service account JSON.
     * If empty, uses {@code <cwd>/../eldritch-horror-453809-abc57eeff771.json} (repo root when cwd is {@code backend}).
     */
    @Value("${eldritch.firebase.credentials:}")
    private String credentialsPath;

    @Bean
    public Firestore firestore() throws IOException {
        GoogleCredentials creds;
        if (useApplicationDefaultCredentials) {
            creds = GoogleCredentials.getApplicationDefault();
        } else {
            Path p;
            if (credentialsPath != null && !credentialsPath.isBlank()) {
                p = Path.of(credentialsPath);
            } else {
                String gac = System.getenv("GOOGLE_APPLICATION_CREDENTIALS");
                p = (gac != null && !gac.isBlank())
                        ? Path.of(gac)
                        : Path.of(System.getProperty("user.dir"))
                                .resolve("..")
                                .resolve("eldritch-horror-453809-abc57eeff771.json")
                                .normalize();
            }
            try (FileInputStream in = new FileInputStream(p.toFile())) {
                creds = GoogleCredentials.fromStream(in);
            }
        }

        var builder = FirestoreOptions.newBuilder()
                .setCredentials(creds)
                .setDatabaseId("ehdb");
        if (useApplicationDefaultCredentials) {
            String project = System.getenv("GOOGLE_CLOUD_PROJECT");
            if (project == null || project.isBlank()) {
                project = "eldritch-horror-453809";
            }
            builder.setProjectId(project);
        }
        return builder.build().getService();
    }
}