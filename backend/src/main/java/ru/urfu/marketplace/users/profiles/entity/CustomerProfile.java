package ru.urfu.marketplace.users.profiles.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import ru.urfu.marketplace.users.profiles.dto.CompanyInput;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileUpdate;

import java.util.UUID;

@Entity
@Table(name = "customer_profiles")
public class CustomerProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    private String jobTitle;

    @Column(name = "company_name", length = 255)
    private String companyName;

    @Column(name = "company_inn", length = 12)
    private String companyInn;

    @Column(name = "company_website", length = 255)
    private String companyWebsite;

    @Column(name = "company_description", columnDefinition = "text")
    private String companyDescription;

    protected CustomerProfile() {}

    public CustomerProfile(UUID userId, String companyName, String companyInn,
                           String companyWebsite, String companyDescription) {
        this.userId = userId;
        this.companyName = companyName;
        this.companyInn = companyInn;
        this.companyWebsite = companyWebsite;
        this.companyDescription = companyDescription;
    }

    public void update(CustomerProfileUpdate update) {
        jobTitle = update.jobTitle();
        var company = update.company();
        companyName = company == null ? null : company.name();
        companyInn = company == null ? null : company.inn();
        companyWebsite = company == null ? null : company.website();
        companyDescription = company == null ? null : company.description();
    }

    public CustomerProfileResponse toResponse() {
        var company = companyName == null ? null : new CompanyInput(companyName, companyInn, companyWebsite, companyDescription);
        return new CustomerProfileResponse(userId, jobTitle, company);
    }
}
