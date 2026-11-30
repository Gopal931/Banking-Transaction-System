package com.newgen.banking.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.UrlResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

import java.lang.reflect.Method;
import java.net.URL;
import java.util.Enumeration;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionConfigTest {

    @Test
    @DisplayName("1. Production profile disables SQL logging, formatting, and sets safe server settings")
    void testProductionProfileDisablesSqlLoggingAndSetsSafeDefaults() throws Exception {
        Properties prodProps = loadMainResourceProperties("application-prod.properties");

        assertThat(prodProps.getProperty("spring.jpa.show-sql")).isEqualTo("false");
        assertThat(prodProps.getProperty("spring.jpa.properties.hibernate.format_sql")).isEqualTo("false");
        assertThat(prodProps.getProperty("logging.level.org.hibernate.SQL")).isEqualTo("WARN");
        assertThat(prodProps.getProperty("logging.level.org.hibernate.orm.jdbc.bind")).isEqualTo("WARN");
        assertThat(prodProps.getProperty("server.forward-headers-strategy")).isEqualTo("framework");
        assertThat(prodProps.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(prodProps.getProperty("server.error.include-message")).isEqualTo("never");
        assertThat(prodProps.getProperty("server.error.include-binding-errors")).isEqualTo("never");
        assertThat(prodProps.getProperty("server.error.include-exception")).isEqualTo("false");
        assertThat(prodProps.getProperty("spring.datasource.password")).isNull();
    }

    @Test
    @DisplayName("2. Base application.properties preserves local defaults and safe server error settings")
    void testBaseApplicationPropertiesSafeDefaults() throws Exception {
        Properties baseProps = loadMainResourceProperties("application.properties");

        MockEnvironment env = new MockEnvironment();
        String resolvedDbUrl = env.resolvePlaceholders(baseProps.getProperty("spring.datasource.url"));
        String resolvedCors = env.resolvePlaceholders(baseProps.getProperty("app.cors.allowed-origins"));

        assertThat(resolvedDbUrl).isEqualTo("jdbc:postgresql://localhost:5432/banking_db");
        assertThat(resolvedCors).isEqualTo("http://localhost:5173");
        assertThat(baseProps.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(baseProps.getProperty("server.error.include-message")).isEqualTo("never");
        assertThat(baseProps.getProperty("server.error.include-binding-errors")).isEqualTo("never");
        assertThat(baseProps.getProperty("server.error.include-exception")).isEqualTo("false");
    }

    @Test
    @DisplayName("3. CorsConfig uses configured single origin and preserves methods/credentials")
    void testCorsConfigUsesConfiguredOrigin() throws Exception {
        CorsConfig corsConfig = new CorsConfig("https://app.newgenbank.example");
        assertThat(corsConfig.getAllowedOrigins()).containsExactly("https://app.newgenbank.example");

        Map<String, CorsConfiguration> mappings = extractCorsMappings(corsConfig);
        CorsConfiguration rootConfig = mappings.get("/**");
        assertThat(rootConfig).isNotNull();
        assertThat(rootConfig.getAllowedOrigins()).containsExactly("https://app.newgenbank.example");
        assertThat(rootConfig.getAllowedMethods())
                .containsExactlyInAnyOrder("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH");
        assertThat(rootConfig.getAllowedHeaders()).containsExactly("*");
        assertThat(rootConfig.getAllowCredentials()).isTrue();
    }

    @Test
    @DisplayName("4. CorsConfig trims whitespace and ignores empty entries for multiple comma-separated origins")
    void testCorsConfigMultipleCommaSeparatedOrigins() throws Exception {
        CorsConfig corsConfig = new CorsConfig(
                " https://app.newgenbank.example , , http://localhost:5173 ,  ");

        assertThat(corsConfig.getAllowedOrigins())
                .containsExactly("https://app.newgenbank.example", "http://localhost:5173");

        Map<String, CorsConfiguration> mappings = extractCorsMappings(corsConfig);
        assertThat(mappings.get("/**").getAllowedOrigins())
                .containsExactly("https://app.newgenbank.example", "http://localhost:5173");
    }

    @Test
    @DisplayName("5. CorsConfig defaults blank input to http://localhost:5173 and rejects wildcard origin")
    void testCorsConfigDefaultAndWildcardRejection() {
        CorsConfig defaultCors = new CorsConfig(" , ");
        assertThat(defaultCors.getAllowedOrigins()).containsExactly("http://localhost:5173");

        assertThatThrownBy(() -> new CorsConfig("http://localhost:5173, *"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Wildcard");
    }

    private Properties loadMainResourceProperties(String filename) throws Exception {
        Enumeration<URL> urls = getClass().getClassLoader().getResources(filename);
        while (urls.hasMoreElements()) {
            URL url = urls.nextElement();
            String urlText = url.toString();
            if (urlText.contains("/target/classes/") || urlText.contains("\\target\\classes\\")) {
                return PropertiesLoaderUtils.loadProperties(new UrlResource(url));
            }
        }
        throw new IllegalStateException("Main resource not found on classpath: " + filename);
    }

    @SuppressWarnings("unchecked")
    private Map<String, CorsConfiguration> extractCorsMappings(CorsConfig corsConfig) throws Exception {
        CorsRegistry registry = new CorsRegistry();
        corsConfig.addCorsMappings(registry);
        Method getCorsConfigurations = CorsRegistry.class.getDeclaredMethod("getCorsConfigurations");
        getCorsConfigurations.setAccessible(true);
        return (Map<String, CorsConfiguration>) getCorsConfigurations.invoke(registry);
    }
}
