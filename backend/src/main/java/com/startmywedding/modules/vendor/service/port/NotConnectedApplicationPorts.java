package com.startmywedding.modules.vendor.service.port;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.multipart.MultipartFile;

/**
 * TEMPORARY (SMW-96): placeholder ports so the app starts before the real adapters exist.
 * Step 5a replaces the gateway bean with the adapter to LP's code; step 5b deletes this class.
 */
@Configuration
public class NotConnectedApplicationPorts {

    @Bean
    VendorApplicantGateway notConnectedApplicantGateway() {
        return new VendorApplicantGateway() {
            @Override
            public Long requireApplicant(String token) {
                throw new IllegalStateException("Vendor applicant gateway is not connected yet");
            }

            @Override
            public Long submitApplication(String token) {
                throw new IllegalStateException("Vendor applicant gateway is not connected yet");
            }
        };
    }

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
