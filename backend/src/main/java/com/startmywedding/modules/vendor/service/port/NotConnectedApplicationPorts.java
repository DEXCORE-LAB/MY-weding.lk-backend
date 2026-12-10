package com.startmywedding.modules.vendor.service.port;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.multipart.MultipartFile;

/**
 * TEMPORARY (SMW-96): placeholder proof storage so the app starts before KL's private upload (SMW-91) exists.
 * The gateway is real since step 5a (AuthVendorApplicantGateway); step 5b deletes this class.
 */
@Configuration
public class NotConnectedApplicationPorts {

    @Bean
    ApplicationProofStorage notConnectedProofStorage() {
        return new ApplicationProofStorage() {
            @Override
            public String storePrivate(MultipartFile file) {
                throw new IllegalStateException("Application proof storage is not connected yet");
            }

            @Override
            public void delete(String key) {
                throw new IllegalStateException("Application proof storage is not connected yet");
            }
        };
    }
}
