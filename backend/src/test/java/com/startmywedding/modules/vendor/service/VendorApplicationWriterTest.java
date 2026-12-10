package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.dto.response.VendorApplicationResponse;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorApplication;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorApplicationRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.port.VendorApplicantGateway;

// The transactional writer with mocked repositories. Real rollback is tested in step 5a.
class VendorApplicationWriterTest {

    private static final String TOKEN = "raw-token";
    private static final Long USER_ID = 7L;
    private static final Long VENDOR_ID = 50L;
    private static final String KEY = "private/documents/abc.pdf";

    private final VendorApplicantGateway gateway = mock(VendorApplicantGateway.class);
    private final UserService userService = mock(UserService.class);
    private final VendorRepository vendorRepository = mock(VendorRepository.class);
    private final VendorCategoryRepository categoryRepository = mock(VendorCategoryRepository.class);
    private final VendorApplicationRepository applicationRepository = mock(VendorApplicationRepository.class);
    private final VendorApplicationWriter writer = new VendorApplicationWriter(gateway, userService, vendorRepository,
            categoryRepository, applicationRepository);

    private final VendorCategory photographer = category(1L, "PHOTOGRAPHER");
    private final VendorCategory decorator = category(2L, "DECORATOR");

    @BeforeEach
    void setUp() {
        when(gateway.submitApplication(TOKEN)).thenReturn(USER_ID);
        when(userService.findAccountById(USER_ID)).thenReturn(Optional.of(new UserAccount(USER_ID,
                "lotus@example.com", "hash", Role.VENDOR, "Lotus Owner", true,
                VendorAccountStatus.PENDING_REVIEW)));
        when(categoryRepository.findByCode("PHOTOGRAPHER")).thenReturn(Optional.of(photographer));
        when(categoryRepository.findByCode("DECORATOR")).thenReturn(Optional.of(decorator));
        when(vendorRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());
        when(vendorRepository.save(any(Vendor.class))).thenAnswer(inv -> {
            Vendor v = inv.getArgument(0);
            if (v.getId() == null) {
                v.setId(VENDOR_ID);
            }
            return v;
        });
        when(applicationRepository.save(any(VendorApplication.class))).thenAnswer(inv -> {
            VendorApplication a = inv.getArgument(0);
            a.setId(12L);
            return a;
        });
    }

    // ---- New vendor ----

    @Test
    void newVendorWithPdf() {
        VendorApplicationResponse response = writer.write(TOKEN, submission(request("PHOTOGRAPHER")), KEY);

        assertThat(response).isEqualTo(new VendorApplicationResponse(12L, VendorApplicationStatus.PENDING));
        Vendor vendor = savedVendor();
        assertThat(vendor.getUserId()).isEqualTo(USER_ID);
        assertThat(vendor.getCategory()).isSameAs(photographer);
        assertThat(vendor.getBusinessName()).isEqualTo("Lotus Studio");
        assertThat(vendor.getPhone()).isEqualTo("+94771234567");
        assertThat(vendor.getDistrict()).isEqualTo(District.COLOMBO);
        assertThat(vendor.getDescription()).isEqualTo("Wedding photos");
        assertThat(vendor.getEmail()).isEqualTo("lotus@example.com");
        assertThat(vendor.isVerifiedDocument()).isTrue();
        assertThat(vendor.getStatus()).isEqualTo(VendorStatus.PENDING);

        VendorApplication application = savedApplication();
        assertThat(application.getVendorId()).isEqualTo(VENDOR_ID);
        assertThat(application.getProofDocumentKey()).isEqualTo(KEY);
        assertThat(application.getSocialLink()).isEqualTo("https://facebook.com/lotus");
        assertThat(application.getStatus()).isEqualTo(VendorApplicationStatus.PENDING);
        assertThat(application.getSubmittedAt()).isNotNull();
        verify(vendorRepository, never()).changeCategoryIfRejected(anyLong(), any(), any());
    }

    @Test
    void newVendorWithLinkOnlyIsNotDocumentVerified() {
        writer.write(TOKEN, submission(request("PHOTOGRAPHER")), null);

        assertThat(savedVendor().isVerifiedDocument()).isFalse();
        assertThat(savedApplication().getProofDocumentKey()).isNull();
    }

    @Test
    void textIsTrimmedAndBlankOptionalsBecomeNull() {
        VendorApplicationRequest messy = new VendorApplicationRequest("  Lotus Studio ", " +94771234567 ",
                "PHOTOGRAPHER", "COLOMBO", "   ", "  ");
        writer.write(TOKEN, submission(messy), KEY);

        Vendor vendor = savedVendor();
        assertThat(vendor.getBusinessName()).isEqualTo("Lotus Studio");
        assertThat(vendor.getPhone()).isEqualTo("+94771234567");
        assertThat(vendor.getDescription()).isNull();
        assertThat(savedApplication().getSocialLink()).isNull();
    }

    @Test
    void tokenIsUsedBeforeAnythingIsSaved() {
        writer.write(TOKEN, submission(request("PHOTOGRAPHER")), KEY);

        InOrder order = inOrder(gateway, vendorRepository, applicationRepository);
        order.verify(gateway).submitApplication(TOKEN);
        order.verify(vendorRepository).save(any(Vendor.class));
        order.verify(applicationRepository).save(any(VendorApplication.class));
    }

    // ---- Re-apply ----

    @Test
    void reapplyWithSameCategoryUpdatesDetailsWithoutTheCategoryQuery() {
        Vendor rejected = existing(VendorStatus.REJECTED, photographer);
        rejected.setVerifiedDocument(true);
        when(vendorRepository.findByUserId(USER_ID)).thenReturn(Optional.of(rejected));

        writer.write(TOKEN, submission(request("PHOTOGRAPHER")), null);

        Vendor vendor = savedVendor();
        assertThat(vendor).isSameAs(rejected);
        assertThat(vendor.getStatus()).isEqualTo(VendorStatus.PENDING);
        assertThat(vendor.getBusinessName()).isEqualTo("Lotus Studio");
        assertThat(vendor.getDistrict()).isEqualTo(District.COLOMBO);
        // This submission has no PDF
        assertThat(vendor.isVerifiedDocument()).isFalse();
        // Untouched by the form
        assertThat(vendor.getAddress()).isEqualTo("Old address");
        assertThat(savedApplication().getVendorId()).isEqualTo(VENDOR_ID);
        verify(vendorRepository, never()).changeCategoryIfRejected(anyLong(), any(), any());
    }

    @Test
    void reapplyWithNewCategoryUsesTheGuardedUpdateAndReloads() {
        Vendor rejected = existing(VendorStatus.REJECTED, photographer);
        Vendor reloaded = existing(VendorStatus.REJECTED, decorator);
        when(vendorRepository.findByUserId(USER_ID)).thenReturn(Optional.of(rejected));
        when(vendorRepository.changeCategoryIfRejected(eq(VENDOR_ID), eq(decorator), any())).thenReturn(1);
        when(vendorRepository.findById(VENDOR_ID)).thenReturn(Optional.of(reloaded));

        writer.write(TOKEN, submission(request("DECORATOR")), KEY);

        // Changes go to the fresh copy, not the detached one
        Vendor vendor = savedVendor();
        assertThat(vendor).isSameAs(reloaded);
        assertThat(vendor.getStatus()).isEqualTo(VendorStatus.PENDING);
        assertThat(vendor.getBusinessName()).isEqualTo("Lotus Studio");
        assertThat(vendor.isVerifiedDocument()).isTrue();
        verify(vendorRepository).changeCategoryIfRejected(eq(VENDOR_ID), eq(decorator), any());
        verify(applicationRepository).save(any(VendorApplication.class));
    }

    @Test
    void categoryUpdateThatHitsNoRowGives409() {
        when(vendorRepository.findByUserId(USER_ID))
                .thenReturn(Optional.of(existing(VendorStatus.REJECTED, photographer)));
        when(vendorRepository.changeCategoryIfRejected(eq(VENDOR_ID), eq(decorator), any())).thenReturn(0);

        assertNotAllowed(() -> writer.write(TOKEN, submission(request("DECORATOR")), KEY));
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = { "PENDING", "APPROVED", "SUSPENDED" })
    void vendorThatIsNotRejectedGets409(VendorStatus status) {
        when(vendorRepository.findByUserId(USER_ID)).thenReturn(Optional.of(existing(status, photographer)));

        assertNotAllowed(() -> writer.write(TOKEN, submission(request("PHOTOGRAPHER")), KEY));
        verify(vendorRepository, never()).changeCategoryIfRejected(anyLong(), any(), any());
    }

    // ---- Helpers ----

    private void assertNotAllowed(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(DuplicateResourceException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED));
        verify(vendorRepository, never()).save(any(Vendor.class));
        verify(applicationRepository, never()).save(any(VendorApplication.class));
    }

    private Vendor savedVendor() {
        ArgumentCaptor<Vendor> captor = ArgumentCaptor.forClass(Vendor.class);
        verify(vendorRepository).save(captor.capture());
        return captor.getValue();
    }

    private VendorApplication savedApplication() {
        ArgumentCaptor<VendorApplication> captor = ArgumentCaptor.forClass(VendorApplication.class);
        verify(applicationRepository).save(captor.capture());
        return captor.getValue();
    }

    private static ApplicationSubmission submission(VendorApplicationRequest request) {
        return new ApplicationSubmission(request, null);
    }

    private static VendorApplicationRequest request(String category) {
        return new VendorApplicationRequest("Lotus Studio", "+94771234567", category, "COLOMBO", "Wedding photos",
                "https://facebook.com/lotus");
    }

    private static Vendor existing(VendorStatus status, VendorCategory category) {
        Vendor vendor = new Vendor();
        vendor.setId(VENDOR_ID);
        vendor.setUserId(USER_ID);
        vendor.setCategory(category);
        vendor.setBusinessName("Old Name");
        vendor.setDistrict(District.KANDY);
        vendor.setAddress("Old address");
        vendor.setStatus(status);
        return vendor;
    }

    private static VendorCategory category(Long id, String code) {
        VendorCategory category = new VendorCategory();
        category.setId(id);
        category.setCode(code);
        return category;
    }
}
