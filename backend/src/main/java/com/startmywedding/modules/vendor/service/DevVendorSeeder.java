package com.startmywedding.modules.vendor.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.CategoryAttributeRepository;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

/**
 * Dev only: fake vendors for trying out the directory, created once if DEMO_VENDOR_PASSWORD is set.
 * Users are created through UserService; everything is fictional (example.com emails, "Demo" names).
 */
@Component
@Profile("dev")
public class DevVendorSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevVendorSeeder.class);

    static final String DEMO_COUPLE_EMAIL = "demo.couple01@example.com";
    static final String DEMO_BRIDE = "Demo Bride";
    static final String DEMO_GROOM = "Demo Groom";
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserService userService;
    private final VendorAccountService vendorAccountService;
    private final VendorCategoryRepository categoryRepository;
    private final CategoryAttributeRepository attributeRepository;
    private final VendorRepository vendorRepository;
    private final VendorPackageRepository packageRepository;
    private final PackageAttributeValueRepository valueRepository;
    private final String password;

    public DevVendorSeeder(UserService userService,
            VendorAccountService vendorAccountService,
            VendorCategoryRepository categoryRepository,
            CategoryAttributeRepository attributeRepository,
            VendorRepository vendorRepository,
            VendorPackageRepository packageRepository,
            PackageAttributeValueRepository valueRepository,
            @Value("${app.demo.vendor-password:}") String password) {
        this.userService = userService;
        this.vendorAccountService = vendorAccountService;
        this.categoryRepository = categoryRepository;
        this.attributeRepository = attributeRepository;
        this.vendorRepository = vendorRepository;
        this.packageRepository = packageRepository;
        this.valueRepository = valueRepository;
        this.password = password == null ? "" : password;
    }

    static String vendorEmail(int number) {
        return String.format("demo.vendor%02d@example.com", number);
    }

    // Fictional test phone that passes VendorFieldRules, so the profile page can save (SMW-121)
    static String demoPhone(int number) {
        return String.format("+9477000%04d", number);
    }

    // One transaction: if anything fails, no half-created demo data is left behind.
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (password.isBlank()) {
            log.info("No DEMO_VENDOR_PASSWORD in .env, demo vendors not created");
            return;
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            log.warn("DEMO_VENDOR_PASSWORD is shorter than 8 characters, demo vendors not created");
            return;
        }
        if (userService.existsByEmail(vendorEmail(1))) {
            markDemoAccountsVerified();
            addMissingDemoPhones();
            addMissingCoupleNames();
            log.info("Demo vendors already exist, skipped");
            return;
        }
        // Someone may have registered one of these emails by hand; don't fail startup over it
        List<String> emails = new ArrayList<>();
        for (int i = 1; i <= APPROVED.size() + PENDING.size(); i++) {
            emails.add(vendorEmail(i));
        }
        emails.add(DEMO_COUPLE_EMAIL);
        List<String> taken = emails.stream().filter(userService::existsByEmail).toList();
        if (!taken.isEmpty()) {
            log.warn("{} demo email(s) already in use, demo vendors not created", taken.size());
            return;
        }

        Map<String, VendorCategory> categories = categoryRepository.findAll().stream()
                .collect(Collectors.toMap(VendorCategory::getCode, c -> c));
        Long coupleId = userService.createCouple(DEMO_COUPLE_EMAIL, password, DEMO_BRIDE, DEMO_GROOM, null,
                Instant.now()).id();
        // Demo accounts skip the verify-email step (SMW-51)
        userService.markEmailVerified(coupleId);

        int number = 0;
        Vendor firstPhotographer = null;
        for (DemoVendor demo : APPROVED) {
            Vendor vendor = createVendor(++number, demo, VendorStatus.APPROVED, categories);
            if (firstPhotographer == null && demo.category().equals("PHOTOGRAPHER")) {
                firstPhotographer = vendor;
            }
        }
        for (DemoVendor demo : PENDING) {
            createVendor(++number, demo, VendorStatus.PENDING, categories);
        }
        addHiddenPackages(firstPhotographer, coupleId);

        log.info("Created {} demo vendors ({} approved, {} pending) and demo couple user {}",
                number, APPROVED.size(), PENDING.size(), coupleId);
    }

    // Demo accounts seeded before SMW-51 are still unverified; does nothing for the rest
    private void markDemoAccountsVerified() {
        List<String> emails = new ArrayList<>();
        for (int i = 1; i <= APPROVED.size() + PENDING.size(); i++) {
            emails.add(vendorEmail(i));
        }
        emails.add(DEMO_COUPLE_EMAIL);
        emails.forEach(email -> userService.findAccountByEmail(email)
                .ifPresent(account -> userService.markEmailVerified(account.id())));
    }

    // Demo vendors seeded before SMW-121 have no phone; fills only empty ones, a phone set by hand stays
    private void addMissingDemoPhones() {
        for (int i = 1; i <= APPROVED.size() + PENDING.size(); i++) {
            int number = i;
            userService.findAccountByEmail(vendorEmail(number))
                    .flatMap(account -> vendorRepository.findByUserId(account.id()))
                    .filter(vendor -> vendor.getPhone() == null)
                    .ifPresent(vendor -> vendor.setPhone(demoPhone(number)));
        }
    }

    // A demo couple seeded before SMW-156 has no names, and the gallery needs them; a name set by hand stays
    private void addMissingCoupleNames() {
        userService.findAccountByEmail(DEMO_COUPLE_EMAIL)
                .ifPresent(account -> userService.fillEmptyCoupleNames(account.id(), DEMO_BRIDE, DEMO_GROOM));
    }

    private Vendor createVendor(int number, DemoVendor demo, VendorStatus status,
            Map<String, VendorCategory> categories) {
        String email = vendorEmail(number);
        Long userId = userService.createUser(email, password, String.format("Demo Vendor %02d", number), null,
                Role.VENDOR).id();
        userService.markEmailVerified(userId);
        // Same account steps as a real vendor (SMW-90): submitted, then approved if the demo row is
        vendorAccountService.submitApplication(userId);
        if (status == VendorStatus.APPROVED) {
            vendorAccountService.approve(userId);
        }

        VendorCategory category = categories.get(demo.category());
        if (category == null) {
            throw new IllegalStateException("Unknown demo category " + demo.category());
        }
        Vendor vendor = new Vendor();
        vendor.setUserId(userId);
        vendor.setCategory(category);
        vendor.setBusinessName(demo.name());
        vendor.setDescription(demo.description());
        vendor.setDistrict(demo.district());
        vendor.setAddress(demo.address());
        vendor.setLatitude(demo.latitude() == null ? null : new BigDecimal(demo.latitude()));
        vendor.setLongitude(demo.longitude() == null ? null : new BigDecimal(demo.longitude()));
        vendor.setEmail(email);
        vendor.setPhone(demoPhone(number));
        vendor.setStatus(status);
        vendorRepository.save(vendor);

        Map<String, CategoryAttribute> attributes = attributeRepository
                .findByCategoryIdOrderByDisplayOrderAsc(category.getId()).stream()
                .collect(Collectors.toMap(CategoryAttribute::getAttrKey, a -> a));
        int order = 0;
        for (DemoPackage demoPackage : demo.packages()) {
            VendorPackage pkg = savePackage(vendor, demoPackage.name(), demoPackage.price(), demoPackage.advance(),
                    PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, ++order, null);
            demoPackage.values().forEach((key, value) -> {
                CategoryAttribute attribute = attributes.get(key);
                if (attribute == null) {
                    throw new IllegalStateException("Unknown field " + key + " for " + demo.category());
                }
                PackageAttributeValue v = new PackageAttributeValue();
                v.setVendorPackage(pkg);
                v.setAttribute(attribute);
                v.setAttrValue(value);
                valueRepository.save(v);
            });
        }
        return vendor;
    }

    // Cheaper than the public ones on purpose: if they leaked, the starting price would show it.
    private void addHiddenPackages(Vendor vendor, Long coupleId) {
        savePackage(vendor, "Draft - Mini Shoot", "30000", 10, PackageVisibility.PUBLIC, PackageStatus.DRAFT, 10, null);
        savePackage(vendor, "Private - Custom Package for Demo Couple", "40000", 15, PackageVisibility.PRIVATE,
                PackageStatus.PUBLISHED, 11, coupleId);
        VendorPackage deleted = savePackage(vendor, "Deleted - Old Package", "20000", 10, PackageVisibility.PUBLIC,
                PackageStatus.PUBLISHED, 12, null);
        deleted.setDeletedAt(Instant.now());
    }

    private VendorPackage savePackage(Vendor vendor, String name, String price, int advance,
            PackageVisibility visibility, PackageStatus status, int order, Long coupleId) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName(name);
        pkg.setPrice(new BigDecimal(price));
        pkg.setAdvancePercent(advance);
        pkg.setVisibility(visibility);
        pkg.setStatus(status);
        pkg.setDisplayOrder(order);
        pkg.setCustomForCoupleId(coupleId);
        return packageRepository.save(pkg);
    }

    // ---- the demo data (all fictional) ----

    record DemoPackage(String name, String price, int advance, Map<String, String> values) {
    }

    record DemoVendor(String name, String category, District district, String address, String latitude,
            String longitude, String description, List<DemoPackage> packages) {
    }

    // key/value pairs, kept in the order given
    private static DemoPackage pkg(String name, String price, int advance, String... keyValues) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            values.put(keyValues[i], keyValues[i + 1]);
        }
        return new DemoPackage(name, price, advance, values);
    }

    private static DemoVendor vendor(String name, String category, District district, String address,
            String latitude, String longitude, String description, DemoPackage... packages) {
        return new DemoVendor(name, category, district, address, latitude, longitude, description, List.of(packages));
    }

    static final List<DemoVendor> APPROVED = List.of(
            vendor("Demo Lotus Reception Hall", "RECEPTION_HALL", District.COLOMBO,
                    "No. 12, Demo Road, Colombo 07", "6.911200", "79.861500",
                    "A bright ballroom in the city with air conditioning, a dance floor and parking for guests. "
                            + "Our team handles the hall setup so the couple can enjoy the day without worrying about details.",
                    pkg("Silver Package", "350000", 15, "max_guests", "200", "table_count", "20", "chair_count", "200",
                            "menu_included", "false"),
                    pkg("Gold Package", "650000", 20, "max_guests", "400", "table_count", "40", "chair_count", "400",
                            "menu_included", "true"),
                    pkg("Platinum Package", "950000", 20, "max_guests", "600", "table_count", "60", "chair_count", "600",
                            "menu_included", "true")),
            vendor("Demo Hillside Banquet Hall", "RECEPTION_HALL", District.KANDY,
                    "No. 5, Demo Hill Lane, Kandy", "7.290600", "80.633700",
                    "A hall with a view of the hills, made for traditional and modern weddings.",
                    pkg("Classic Package", "280000", 15, "max_guests", "150", "table_count", "15", "chair_count", "150",
                            "menu_included", "true")),
            vendor("Demo Lagoon View Hall", "RECEPTION_HALL", District.GAMPAHA,
                    "No. 88, Demo Lake Road, Gampaha", null, null,
                    "A garden hall next to a quiet lagoon, with space for an outdoor poruwa ceremony.",
                    pkg("Garden Package", "300000", 10, "max_guests", "250", "table_count", "25", "chair_count", "250")),
            vendor("Demo Moonlight Studio", "PHOTOGRAPHER", District.COLOMBO,
                    "No. 3, Demo Studio Lane, Colombo 05", "6.888500", "79.865600",
                    "Natural, candid wedding photography with edited albums and pre-shoots.",
                    pkg("Essential Coverage", "85000", 15, "coverage_hours", "6", "photo_count", "300",
                            "album_included", "false", "pre_shoot_included", "false"),
                    pkg("Premium Coverage", "165000", 20, "coverage_hours", "10", "photo_count", "600",
                            "album_included", "true", "pre_shoot_included", "true")),
            vendor("Demo Frame and Light Photography", "PHOTOGRAPHER", District.GALLE,
                    "No. 21, Demo Fort Street, Galle", "6.053500", "80.221000",
                    "Beach and heritage photo shoots along the southern coast.",
                    pkg("Coastal Package", "120000", 15, "coverage_hours", "8", "photo_count", "400",
                            "album_included", "true")),
            vendor("Demo Golden Hour Photography", "PHOTOGRAPHER", District.KURUNEGALA,
                    "No. 9, Demo Rock Road, Kurunegala", "7.486300", "80.364700",
                    "Small team, honest prices, warm golden-hour portraits.",
                    pkg("Half Day", "70000", 10, "coverage_hours", "5", "photo_count", "250")),
            vendor("Demo Storyline Films", "VIDEOGRAPHER", District.COLOMBO,
                    "No. 40, Demo Film Avenue, Colombo 03", null, null,
                    "Cinematic wedding films and short highlight reels, with drone shots where allowed.",
                    pkg("Highlights Film", "95000", 15, "coverage_hours", "6", "video_minutes", "15",
                            "drone_included", "false"),
                    pkg("Full Story Film", "140000", 20, "coverage_hours", "8", "video_minutes", "30",
                            "drone_included", "true"),
                    pkg("Two Day Film", "220000", 20, "coverage_hours", "16", "video_minutes", "45",
                            "drone_included", "true")),
            vendor("Demo Peacock Videography", "VIDEOGRAPHER", District.MATARA,
                    "No. 7, Demo Beach Road, Matara", "5.954900", "80.555000",
                    "Wedding videos with traditional music and slow-motion dance scenes.",
                    pkg("Standard Video", "110000", 15, "coverage_hours", "8", "video_minutes", "20")),
            vendor("Demo Jasmine Decor", "DECORATOR", District.COLOMBO,
                    "No. 14, Demo Flower Lane, Colombo 06", null, null,
                    "Hall and poruwa decorations in traditional Kandyan and modern styles.",
                    pkg("Kandyan Theme", "180000", 15, "theme", "Traditional Kandyan", "setup_hours", "6",
                            "poruwa_decoration_included", "true", "table_centerpieces", "20")),
            vendor("Demo Petal Craft Decorations", "DECORATOR", District.JAFFNA,
                    "No. 2, Demo Temple Road, Jaffna", "9.661500", "80.025500",
                    "Colourful garden-style decorations for halls and outdoor venues.",
                    pkg("Garden Theme", "95000", 10, "theme", "Garden", "setup_hours", "4")),
            vendor("Demo Blossom Florists", "FLORIST", District.NUWARA_ELIYA,
                    "No. 6, Demo Garden Road, Nuwara Eliya", "6.949700", "80.789100",
                    "Fresh hill-country flowers for bouquets and hall arrangements.",
                    pkg("Bouquet Set", "45000", 10, "bouquet_count", "3", "flower_type", "Roses and orchids",
                            "hall_flowers_included", "false"),
                    pkg("Full Flowers", "120000", 15, "bouquet_count", "5", "flower_type", "Roses and lilies",
                            "hall_flowers_included", "true")),
            vendor("Demo Spice Garden Caterers", "CATERER", District.KALUTARA,
                    "No. 30, Demo Market Road, Kalutara", "6.585400", "79.960700",
                    "Sri Lankan and Indian buffets, cooked fresh at the venue.",
                    pkg("150 Plates", "240000", 15, "plates_included", "150",
                            "menu_items", "Yellow rice, 4 curries, salad, dessert"),
                    pkg("300 Plates", "450000", 20, "plates_included", "300",
                            "menu_items", "Yellow rice, 6 curries, salad, 2 desserts"),
                    pkg("500 Plates", "720000", 20, "plates_included", "500",
                            "menu_items", "Yellow rice, fried rice, 7 curries, salad, 3 desserts")),
            vendor("Demo Island Feast Catering", "CATERER", District.BATTICALOA,
                    "No. 11, Demo Lagoon Street, Batticaloa", "7.731000", "81.674700",
                    "Seafood and rice and curry buffets for east-coast weddings.",
                    pkg("Seaside Buffet", "200000", 15, "plates_included", "150",
                            "menu_items", "Rice, seafood curry, 3 vegetable curries, dessert")),
            vendor("Demo Kandyan Bride Dressing", "BRIDAL_DRESSING", District.KANDY,
                    "No. 18, Demo Lake View, Kandy", null, null,
                    "Kandyan and Indian bridal dressing with makeup trials and going-away looks.",
                    pkg("Kandyan Bride", "75000", 15, "dressing_style", "Kandyan", "bridesmaids_included", "2",
                            "makeup_trial_included", "true", "going_away_dressing_included", "false"),
                    pkg("Bride and Going Away", "120000", 20, "dressing_style", "Kandyan and Indian",
                            "bridesmaids_included", "4", "makeup_trial_included", "true",
                            "going_away_dressing_included", "true")),
            vendor("Demo Silk Thread Bridal", "BRIDAL_DRESSING", District.MATALE,
                    "No. 4, Demo Spice Road, Matale", "7.467500", "80.623400",
                    "Western bridal dressing and hair styling.",
                    pkg("Western Bride", "60000", 10, "dressing_style", "Western", "makeup_trial_included", "true")),
            vendor("Demo Groom's Corner", "GROOM_WEAR", District.COLOMBO,
                    "No. 22, Demo Tailor Street, Colombo 11", null, null,
                    "Nilame suits and western suits for the groom and groomsmen, to rent or buy.",
                    pkg("Nilame Suit Rental", "35000", 10, "outfit_type", "Nilame suit", "groomsmen_included", "2",
                            "rental", "true")),
            vendor("Demo Sugar Tier Cakes", "WEDDING_CAKE", District.GAMPAHA,
                    "No. 15, Demo Bakery Lane, Gampaha", null, null,
                    "Tiered wedding cakes, cake structures and cake boxes for guests.",
                    pkg("Three Tier Cake", "40000", 10, "weight", "5.5", "tiers", "3", "flavour", "Chocolate",
                            "cake_structure_included", "true")),
            vendor("Demo Rhythm Band", "MUSIC_DJ_BAND", District.COLOMBO,
                    "No. 9, Demo Music Road, Colombo 04", null, null,
                    "A live band and DJ for receptions, with baila, pop and classic love songs.",
                    pkg("DJ Only", "60000", 10, "performance_hours", "4", "band_members", "1",
                            "sound_system_included", "true"),
                    pkg("Live Band", "150000", 15, "performance_hours", "5", "band_members", "7",
                            "sound_system_included", "true"),
                    pkg("Band and DJ Night", "190000", 15, "performance_hours", "7", "band_members", "8",
                            "sound_system_included", "true")),
            vendor("Demo Drum Beat Dancers", "DANCING_TROUPE", District.KANDY,
                    "No. 27, Demo Dance Lane, Kandy", null, null,
                    "Kandyan dancers and drummers for the welcome and the poruwa ceremony.",
                    pkg("Welcome Dance", "55000", 15, "dancer_count", "10", "performance_minutes", "20",
                            "dance_style", "Kandyan dance")),
            vendor("Demo Vintage Wedding Cars", "TRANSPORT", District.GALLE,
                    "No. 1, Demo Garage Road, Galle", null, null,
                    "Decorated vintage cars for the couple, with a driver.",
                    pkg("Vintage Car", "25000", 10, "vehicle_type", "Vintage car", "vehicle_count", "1",
                            "hours_included", "4", "decoration_included", "true")),
            vendor("Demo Paper Lantern Invitations", "INVITATION_CARDS", District.RATNAPURA,
                    "No. 8, Demo Print Street, Ratnapura", "6.682800", "80.399200",
                    "Designed and printed invitation cards in Sinhala, Tamil and English.",
                    pkg("250 Cards", "30000", 10, "card_count", "250", "printing_type", "Foil printing",
                            "envelopes_included", "true")),
            vendor("Demo Poruwa Traditions", "PORUWA_CEREMONY", District.ANURADHAPURA,
                    "No. 3, Demo Temple Lane, Anuradhapura", "8.311400", "80.403700",
                    "A full poruwa ceremony with the structure, ashtaka reciter and jayamangala gatha singers.",
                    pkg("Full Ceremony", "65000", 15, "poruwa_structure_included", "true",
                            "ashtaka_reciter_included", "true", "jayamangala_singers", "4")),
            vendor("Demo Gem Bridal Jewellery", "JEWELLERY", District.RATNAPURA,
                    "No. 19, Demo Gem Street, Ratnapura", null, null,
                    "Bridal jewellery sets to rent or buy, including Kandyan sets.",
                    pkg("Rental Set", "50000", 10, "metal_type", "Gold plated", "set_pieces", "7", "rental", "true"),
                    pkg("22K Gold Set", "850000", 20, "metal_type", "22K gold", "set_pieces", "9", "rental", "false")),
            vendor("Demo Nakath Astrology", "WEDDING_ASTROLOGER", District.HAMBANTOTA,
                    "No. 5, Demo Star Road, Hambantota", "6.124100", "81.118500",
                    "Horoscope matching and auspicious times for the wedding day.",
                    pkg("Matching and Nakath", "8000", 10, "horoscope_matching", "true", "auspicious_times", "true",
                            "consultation_mode", "In person or online")));

    // Must never show up in the public API
    static final List<DemoVendor> PENDING = List.of(
            vendor("Demo Pending Palace Hall", "RECEPTION_HALL", District.COLOMBO,
                    "No. 99, Demo Waiting Road, Colombo 02", null, null,
                    "Waiting for admin approval.",
                    pkg("Pending Package", "99000", 15, "max_guests", "100", "table_count", "10", "chair_count", "100")),
            vendor("Demo Pending Pixels Studio", "PHOTOGRAPHER", District.COLOMBO,
                    "No. 98, Demo Waiting Road, Colombo 02", null, null,
                    "Waiting for admin approval.",
                    pkg("Pending Photos", "60000", 15, "coverage_hours", "4")));
}
