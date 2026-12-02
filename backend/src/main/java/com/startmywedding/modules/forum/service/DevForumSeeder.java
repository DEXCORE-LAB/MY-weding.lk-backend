package com.startmywedding.modules.forum.service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;

// Dev only: demo forum posts by the demo users from DevVendorSeeder, created once
@Component
@Profile("dev")
public class DevForumSeeder {

    private static final Logger log = LoggerFactory.getLogger(DevForumSeeder.class);

    static final String COUPLE_EMAIL = "demo.couple01@example.com";
    // DevVendorSeeder: vendors 01-24 are APPROVED, 25-26 PENDING (must never show up)
    static final int LAST_APPROVED_VENDOR = 24;

    // Authors in the demo data: 0 = the demo couple, otherwise the demo.vendorNN number.
    // Numbers follow the order of DevVendorSeeder's APPROVED list; if that list changes, check these
    private static final int COUPLE = 0;
    private static final int LOTUS_RECEPTION_HALL = 1;
    private static final int MOONLIGHT_STUDIO = 4;
    private static final int FRAME_AND_LIGHT = 5;
    private static final int JASMINE_DECOR = 9;
    private static final int PETAL_CRAFT = 10;
    private static final int SPICE_GARDEN_CATERERS = 12;
    private static final int ISLAND_FEAST_CATERING = 13;
    private static final int KANDYAN_BRIDE_DRESSING = 14;
    private static final int SUGAR_TIER_CAKES = 17;
    private static final int RHYTHM_BAND = 18;
    private static final int DRUM_BEAT_DANCERS = 19;
    private static final int NAKATH_ASTROLOGY = 24;

    private final UserService userService;
    private final ForumAuthorNames authorNames;
    private final ForumPostRepository postRepository;
    private final ForumCommentRepository commentRepository;
    private final MongoTemplate mongoTemplate;

    public DevForumSeeder(UserService userService, ForumAuthorNames authorNames, ForumPostRepository postRepository,
            ForumCommentRepository commentRepository, MongoTemplate mongoTemplate) {
        this.userService = userService;
        this.authorNames = authorNames;
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.mongoTemplate = mongoTemplate;
    }

    static String vendorEmail(int number) {
        return String.format("demo.vendor%02d@example.com", number);
    }

    // Fires after every ApplicationRunner, so DevVendorSeeder has already made the users
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        seed();
    }

    void seed() {
        if (postRepository.count() > 0) {
            log.info("Forum posts already exist, demo forum not seeded");
            return;
        }
        Map<Integer, UserAccount> authors = findAuthors();
        if (authors == null) {
            return;
        }
        Map<Integer, String> names = resolveNames(authors);

        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        int comments = 0;
        for (DemoPost demo : POSTS) {
            Instant postedAt = now.minus(Duration.ofDays(demo.daysAgo())).minus(Duration.ofHours(2));
            ForumPost post = new ForumPost();
            post.setTitle(demo.title());
            post.setBody(demo.body());
            post.setCategory(demo.category());
            UserAccount postAuthor = authors.get(demo.author());
            post.setAuthorId(postAuthor.id());
            post.setAuthorName(names.get(demo.author()));
            post.setAuthorRole(toForumRole(postAuthor.role()));
            post.setReplyCount(demo.comments().size());
            post.setVoteScore(demo.voteScore());
            ForumPost saved = postRepository.save(post);
            setDates(saved.getId(), ForumPost.class, postedAt);

            int number = 0;
            for (DemoComment demoComment : demo.comments()) {
                ForumComment comment = new ForumComment();
                comment.setPostId(saved.getId());
                comment.setBody(demoComment.body());
                UserAccount author = authors.get(demoComment.author());
                comment.setAuthorId(author.id());
                comment.setAuthorName(names.get(demoComment.author()));
                comment.setAuthorRole(toForumRole(author.role()));
                ForumComment savedComment = commentRepository.save(comment);
                // A few hours apart, always after the post
                setDates(savedComment.getId(), ForumComment.class, postedAt.plus(Duration.ofHours(3L * ++number)));
                comments++;
            }
        }
        log.info("Created {} demo forum posts with {} comments", POSTS.size(), comments);
    }

    // null (and a warning) if any demo user is missing or has the wrong role
    private Map<Integer, UserAccount> findAuthors() {
        Map<Integer, UserAccount> authors = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        addAuthor(authors, problems, COUPLE, COUPLE_EMAIL, Role.COUPLE);
        for (int number : vendorNumbers()) {
            addAuthor(authors, problems, number, vendorEmail(number), Role.VENDOR);
        }
        if (!problems.isEmpty()) {
            log.warn("Demo users missing or wrong ({}), demo forum not seeded. "
                    + "Set DEMO_VENDOR_PASSWORD in .env so DevVendorSeeder creates them, then restart", problems);
            return null;
        }
        return authors;
    }

    // Every vendor the demo data uses; only approved ones, so a pending vendor can't slip in
    static Set<Integer> vendorNumbers() {
        Set<Integer> numbers = new TreeSet<>();
        for (DemoPost post : POSTS) {
            numbers.add(post.author());
            post.comments().forEach(c -> numbers.add(c.author()));
        }
        numbers.remove(COUPLE);
        for (int number : numbers) {
            if (number < 1 || number > LAST_APPROVED_VENDOR) {
                throw new IllegalStateException("Demo forum uses vendor " + number + ", which isn't an approved demo vendor");
            }
        }
        return numbers;
    }

    private void addAuthor(Map<Integer, UserAccount> authors, List<String> problems, int number, String email,
            Role role) {
        Optional<UserAccount> account = userService.findAccountByEmail(email);
        if (account.isEmpty() || account.get().role() != role) {
            problems.add(email);
        } else {
            authors.put(number, account.get());
        }
    }

    // One lookup per author; a vendor without a business profile keeps their user name (a warning, still seeded)
    private Map<Integer, String> resolveNames(Map<Integer, UserAccount> authors) {
        Map<Integer, String> names = new LinkedHashMap<>();
        List<String> fallbacks = new ArrayList<>();
        authors.forEach((number, account) -> {
            ForumAuthorNames.AuthorName name = authorNames.resolve(account);
            names.put(number, name.name());
            if (name.fallback()) {
                fallbacks.add(account.email());
            }
        });
        if (!fallbacks.isEmpty()) {
            log.warn("Demo vendors without a business profile ({}), their user name is shown instead", fallbacks);
        }
        return names;
    }

    private static ForumAuthorRole toForumRole(Role role) {
        return role == Role.VENDOR ? ForumAuthorRole.VENDOR : ForumAuthorRole.COUPLE;
    }

    // Auditing always stamps "now" on insert, so set the demo dates afterwards
    private void setDates(String id, Class<?> type, Instant when) {
        mongoTemplate.updateFirst(Query.query(Criteria.where("id").is(id)),
                Update.update("createdAt", when).set("updatedAt", when), type);
    }

    record DemoComment(int author, String body) {
    }

    record DemoPost(ForumCategory category, int author, String title, String body, int voteScore, int daysAgo,
            List<DemoComment> comments) {
    }

    private static DemoComment c(int author, String body) {
        return new DemoComment(author, body);
    }

    // Same topics as the frontend mock (SMW-78); 4 posts per category
    static final List<DemoPost> POSTS = List.of(
            new DemoPost(ForumCategory.COUPLE_DISCUSSIONS, COUPLE,
                    "Poruwa ceremony timing — how long should we plan for?",
                    "Our nekath time is 9.42 am and the hotel wants the hall back by 3 pm. How long did your poruwa "
                            + "ceremony take, including the Jayamangala Gatha and the family photos afterwards?\n\n"
                            + "We also have a short dance item planned and want to make sure lunch isn't rushed.",
                    23, 1, List.of(
                            c(MOONLIGHT_STUDIO, "Most poruwa ceremonies we cover take 45 minutes to an hour, photos included."),
                            c(COUPLE, "Thanks! That leaves plenty of time for lunch then."),
                            c(FRAME_AND_LIGHT, "Keep 15 minutes spare for the family photos, they always run over."))),
            new DemoPost(ForumCategory.COMMON_QUERIES, COUPLE,
                    "Best photographers in Kandy for a December wedding?",
                    "We are getting married at a hotel in Kandy in mid-December and still need a photographer. "
                            + "Looking for someone good with candid shots and drone coverage. Budget is around LKR 250,000.",
                    11, 2, List.of(
                            c(FRAME_AND_LIGHT, "December fills up fast in Kandy, book soon. Ask to see a full album, not just highlights."),
                            c(MOONLIGHT_STUDIO, "Check that drone coverage is allowed at your hotel first."))),
            new DemoPost(ForumCategory.VENDOR_REVIEWS, COUPLE,
                    "Review: Lotus Bridal Studio, Colombo — worth every rupee",
                    "Lotus did my Kandyan bridal dressing and the makeup lasted from the 7 am preparation to the end "
                            + "of the reception. The team arrived early and was calm the whole morning. Highly recommend.",
                    17, 3, List.of(
                            c(KANDYAN_BRIDE_DRESSING, "Thank you so much for the kind words, it was lovely working with you!"))),
            new DemoPost(ForumCategory.VENDOR_DISCUSSIONS, SPICE_GARDEN_CATERERS,
                    "How do you handle last-minute guest count changes?",
                    "Fellow caterers, how much notice do you ask for final numbers? We had a couple add 60 guests two "
                            + "days before the event. Curious what your contracts say about changes after the final count.",
                    8, 4, List.of(
                            c(ISLAND_FEAST_CATERING, "We ask for final numbers 7 days before and charge extra for late additions."),
                            c(LOTUS_RECEPTION_HALL, "Same here for the hall. Putting it clearly in the contract avoids most arguments."),
                            c(SPICE_GARDEN_CATERERS, "Good idea, we'll add a late change fee to ours."))),
            new DemoPost(ForumCategory.COUPLE_DISCUSSIONS, COUPLE,
                    "Homecoming in Galle — beach venue or hotel ballroom?",
                    "Planning our homecoming for April in Galle. A beach venue looks lovely in photos but we are worried "
                            + "about rain and the wind. Has anyone done an outdoor homecoming on the south coast?",
                    15, 5, List.of(
                            c(LOTUS_RECEPTION_HALL, "April can be rainy in the south. If you go outdoors, make sure there's a covered backup."),
                            c(COUPLE, "Good point, we'll ask the venue about a tent."))),
            new DemoPost(ForumCategory.COMMON_QUERIES, COUPLE,
                    "Do we need to book the registrar separately?",
                    "Our venue says they do not arrange the registrar for the marriage registration. Do we contact the "
                            + "Divisional Secretariat ourselves, and how early should we do it before the wedding date?",
                    9, 6, List.of(
                            c(LOTUS_RECEPTION_HALL, "Yes, contact the Divisional Secretariat yourselves. Two to three months ahead is safe."))),
            new DemoPost(ForumCategory.VENDOR_REVIEWS, COUPLE,
                    "Review: Golden Drums Dance Troupe — amazing ves dancers",
                    "The Golden Drums team did the welcome dance and the ashtaka at our wedding in Kurunegala. Guests "
                            + "loved it and they kept perfect time with the nekath. Only small issue was a 15 minute late "
                            + "arrival, which they apologised for straight away.",
                    12, 8, List.of(
                            c(DRUM_BEAT_DANCERS, "Thank you! So glad your guests enjoyed the welcome dance."),
                            c(COUPLE, "It really was a highlight, everyone was filming it."))),
            new DemoPost(ForumCategory.VENDOR_DISCUSSIONS, MOONLIGHT_STUDIO,
                    "Sharing a booking calendar with a second shooter",
                    "For photographers who work with a second shooter: how do you share your booking calendar without "
                            + "giving them access to client details? Looking for a simple setup that works on phones.",
                    4, 9, List.of(
                            c(FRAME_AND_LIGHT, "We share a calendar with only the date and venue, never the couple's contact details."))),
            new DemoPost(ForumCategory.COUPLE_DISCUSSIONS, COUPLE,
                    "Saree or osariya for the going-away?",
                    "I wore an osariya for the poruwa and cannot decide between a lighter saree or a western dress for "
                            + "the going-away. What did you choose and were you comfortable for the drive afterwards?",
                    27, 10, List.of(
                            c(KANDYAN_BRIDE_DRESSING, "A light georgette saree is comfortable and still looks elegant in photos."),
                            c(COUPLE, "That sounds perfect, thank you!"),
                            c(MOONLIGHT_STUDIO, "Pick a colour that stands out from the poruwa outfit, it makes the album nicer."),
                            c(COUPLE, "Great tip, I hadn't thought of the photos."))),
            new DemoPost(ForumCategory.COMMON_QUERIES, COUPLE,
                    "What is a normal advance payment for venues?",
                    "Two hotels in Negombo are asking for a 50% advance to hold our date, which feels high. Is that "
                            + "normal in Sri Lanka, and is any part of the advance refundable if we have to change the date?",
                    14, 12, List.of(
                            c(LOTUS_RECEPTION_HALL, "We ask for 25 percent, but up to 50 is common. Always get the refund rules in writing."),
                            c(ISLAND_FEAST_CATERING, "Some vendors will move the date instead of refunding, worth asking."))),
            new DemoPost(ForumCategory.VENDOR_REVIEWS, COUPLE,
                    "Review: Royal Palms Hotel, Negombo — mixed experience",
                    "The ballroom and food were excellent, but the sound system failed twice during the speeches and the "
                            + "coordinator was hard to reach on the day. Good venue, but confirm the AV setup in advance.",
                    6, 14, List.of(
                            c(LOTUS_RECEPTION_HALL, "Thanks for the honest review, the AV tip is useful for every venue."),
                            c(COUPLE, "No problem, hope it helps someone."))),
            new DemoPost(ForumCategory.VENDOR_DISCUSSIONS, JASMINE_DECOR,
                    "Pricing decoration packages during the April season",
                    "Flower prices almost double around Avurudu and the April wedding rush. Do other decorators raise "
                            + "package prices for that season or absorb the cost? Interested in how you explain it to couples.",
                    2, 16, List.of(
                            c(PETAL_CRAFT, "We add a small seasonal surcharge and explain it when we send the quote."),
                            c(JASMINE_DECOR, "Makes sense, being upfront is better than surprises."))),
            new DemoPost(ForumCategory.COUPLE_DISCUSSIONS, COUPLE,
                    "Small wedding under 100 guests — ideas?",
                    "We want an intimate wedding with close family only, around 80 guests, somewhere near Colombo. Any "
                            + "ideas for venues or a garden setup that still feels special without a big ballroom?",
                    19, 19, List.of(
                            c(PETAL_CRAFT, "A garden setup with fairy lights works beautifully for 80 guests."),
                            c(SPICE_GARDEN_CATERERS, "Small weddings let you spend more per guest on food, couples love that."))),
            new DemoPost(ForumCategory.COMMON_QUERIES, COUPLE,
                    "Should we hire a wedding astrologer for the nekath?",
                    "My parents want to consult an astrologer for the nekath times and the poruwa direction. Is it "
                            + "common to book one through a vendor platform, and what do they usually charge?",
                    0, 22, List.of(
                            c(NAKATH_ASTROLOGY, "Quite common now. Most astrologers charge per consultation, so compare a few first."))),
            new DemoPost(ForumCategory.VENDOR_REVIEWS, COUPLE,
                    "Review: Sweet Layers Cakes, Kandy — beautiful but late",
                    "The cake structure was stunning and tasted great, but it arrived 40 minutes after the agreed time "
                            + "and we had to move the cake cutting. Please confirm the delivery time twice if you book them.",
                    -1, 25, List.of(
                            c(SUGAR_TIER_CAKES, "Sorry to hear about the delay. Confirming the delivery time the day before really helps."),
                            c(COUPLE, "Agreed, we'll tell our friends to do that."))),
            new DemoPost(ForumCategory.VENDOR_DISCUSSIONS, RHYTHM_BAND,
                    "Getting more enquiries outside Colombo",
                    "Most of our bookings come from Colombo and Gampaha. Has anyone had success reaching couples in the "
                            + "North Central or Uva provinces? Wondering if travel costs put couples off.",
                    3, 28, List.of(
                            c(MOONLIGHT_STUDIO, "We list a fixed travel fee per district, couples like knowing it upfront."))));
}
