package com.sbh.shared.web;

import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình Tomcat 11 tăng giới hạn `maxLocaleCount` từ 10 lên 50
 * để tránh lỗi khi trình duyệt gửi nhiều ngôn ngữ trong header `Accept-Language`.
 */
@Configuration
public class TomcatLocaleConfig {

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> tomcatLocaleCustomizer() {
        return factory -> factory.addConnectorCustomizers(connector -> connector.setMaxLocaleCount(50));
    }
}
