package ru.urfu.marketplace.users.verification.checks;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ManualVerificationConfiguration {
    @Bean
    PassportVerification passportVerification() {
        return (request, manualResult) -> manualResult;
    }

    @Bean
    InnVerification innVerification() {
        return (request, manualResult) -> manualResult;
    }

    @Bean
    PortfolioVerification portfolioVerification() {
        return (request, manualResult) -> manualResult;
    }
}
