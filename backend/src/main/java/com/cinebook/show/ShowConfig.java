package com.cinebook.show;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ShowProperties.class)
public class ShowConfig {
}
