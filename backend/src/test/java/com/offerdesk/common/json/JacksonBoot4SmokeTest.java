package com.offerdesk.common.json;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jackson2.autoconfigure.Jackson2AutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Boot 4 migration guard: the codebase uses com.fasterxml Jackson 2 types, while
 * springdoc 3 brings tools.jackson Jackson 3 transitively. The MVC preference and
 * spring.jackson2 properties must keep the Jackson 2 ObjectMapper behavior.
 */
class JacksonBoot4SmokeTest {

    @Test
    void jackson2MapperUsesBoot4Jackson2Properties() throws Exception {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        Jackson2AutoConfiguration.class,
                        JacksonAutoConfiguration.class,
                        HttpMessageConvertersAutoConfiguration.class,
                        WebMvcAutoConfiguration.class))
                .withPropertyValues(
                        "spring.http.converters.preferred-json-mapper=jackson2",
                        "spring.jackson2.property-naming-strategy=SNAKE_CASE",
                        "spring.jackson2.default-property-inclusion=non_null")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(com.fasterxml.jackson.databind.ObjectMapper.class);
                    assertThat(java.util.Arrays.stream(context.getBeanDefinitionNames())
                            .anyMatch(name -> name.contains(
                                    "Jackson2HttpMessageConvertersConfiguration$MappingJackson2HttpMessageConverterConfiguration")))
                            .isTrue();
                    assertThat(java.util.Arrays.stream(context.getBeanDefinitionNames())
                            .anyMatch(name -> name.contains(
                                    "JacksonHttpMessageConvertersConfiguration$JacksonJsonHttpMessageConverterConfiguration")))
                            .isFalse();
                    com.fasterxml.jackson.databind.ObjectMapper mapper =
                            context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class);
                    assertThat(mapper.writeValueAsString(new Sample("a", null)))
                            .isEqualTo("{\"first_name\":\"a\"}");
                });
    }

    record Sample(String firstName, String nickname) {
    }
}
