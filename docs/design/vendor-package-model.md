# Vendor package model (SMW-58)

How vendors, categories and packages will be stored. SMW-59 (entities) and SMW-60 (public vendor API) follow this.

Written by SN, approved by LP on 24 Nov 2026.

## 1. Tables

All tables are in MySQL, module `modules/vendor`. Entities extend `BaseEntity` (`id BIGINT` auto increment + `created_at`, `updated_at`).

| Table | Purpose |
|---|---|
| vendor_category | Fixed list of categories (seed data) |
| category_attribute | Extra fields each category's packages need (seed data) |
| vendor | Vendor business profile, one per vendor user |
| vendor_package | Vendor's packages, public or private |
| package_attribute_value | Values of the category fields for a package |
| package_edit | One row per package edit, for the 2 edits per month rule |

Portfolio images are Sprint 2 (they need S3). SMW-57 uses mock portfolio data until then.

```mermaid
erDiagram
    users ||--o| vendor : has
    vendor_category ||--o{ vendor : has
    vendor_category ||--o{ category_attribute : defines
    vendor ||--o{ vendor_package : offers
    vendor_package ||--o{ package_attribute_value : has
    category_attribute ||--o{ package_attribute_value : for
    vendor_package ||--o{ package_edit : logs
    vendor_package |o--o{ vendor_package : "copied to private"
```

The `users` table comes from LP's SMW-52. The vendor migration is created after that is merged into dev, so it gets a later timestamp and can reference `users` directly. In Java, vendor entities keep user ids as plain `Long` fields, not a link to the User entity, since modules don't use each other's entities. The foreign keys are still in the database.

### vendor_category
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| code | VARCHAR(40) | Unique, e.g. RECEPTION_HALL, WEDDING_ASTROLOGER |
| name | VARCHAR(80) | |
| description | VARCHAR(255) | |
| display_order | INT | |
| active | BOOLEAN | |

Categories to seed: reception hall, photographer, videographer, decorator, florist, caterer, bridal dressing, groom wear, wedding cake, music/DJ/band, dancing troupe, transport, invitation cards, poruwa ceremony, jewellery, wedding astrologer.

### category_attribute
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| category_id | BIGINT | FK vendor_category |
| attr_key | VARCHAR(50) | e.g. table_count. Unique per category |
| label | VARCHAR(80) | e.g. Number of tables |
| data_type | VARCHAR(20) | INTEGER, DECIMAL, TEXT, BOOLEAN |
| unit | VARCHAR(20) | Optional, e.g. hours |
| required | BOOLEAN | |
| display_order | INT | |

### vendor
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| user_id | BIGINT | Unique, FK users |
| category_id | BIGINT | FK vendor_category, can't be changed |
| business_name | VARCHAR(120) | |
| description | TEXT | |
| district | VARCHAR(30) | One of the 25 districts |
| address | VARCHAR(255) | |
| latitude, longitude | DECIMAL(9,6) | Optional, for the map |
| phone | VARCHAR(20) | |
| email | VARCHAR(120) | |
| website_url, facebook_url, instagram_url | VARCHAR(255) | Optional |
| status | VARCHAR(20) | PENDING, APPROVED, REJECTED, SUSPENDED |

Registration (SMW-52) only creates the VENDOR user. The vendor module creates the vendor row with status PENDING. The two get connected after SMW-59 is merged.

Only APPROVED vendors show in the public API. SUSPENDED is used when a vendor is removed. Their listings are hidden but confirmed bookings stay.

A vendor can't delete their profile while they have upcoming confirmed bookings. They contact support instead. (Checked once the booking module exists.)

## 2. Package fields (all categories)

### vendor_package
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| vendor_id | BIGINT | FK vendor |
| name | VARCHAR(120) | |
| description | TEXT | |
| price | DECIMAL(12,2) | One total price in LKR |
| advance_percent | TINYINT | 10 to 20, set by the vendor |
| visibility | VARCHAR(10) | PUBLIC or PRIVATE |
| custom_for_couple_id | BIGINT | Only for private packages, FK users |
| base_package_id | BIGINT | Public package a private one was copied from |
| status | VARCHAR(20) | DRAFT, PUBLISHED, UNPUBLISHED |
| locked | BOOLEAN | Set when a booking is confirmed |
| display_order | INT | |
| deleted_at | DATETIME | Soft delete |

DB checks: advance_percent between 10 and 20, price > 0, a private package must have custom_for_couple_id and a public one must not.

## 3. Category fields

Each category needs different details, like seats for a hall or hours for a photographer. Options we looked at:

| Option | Pros | Cons |
|---|---|---|
| A. A column for every field on vendor_package | Easy to query | Lots of empty columns, a migration for every new field |
| B. One JSON column | Flexible | DB can't validate it, harder to filter |
| C. category_attribute + package_attribute_value | New fields are just seed rows, values can be validated, frontend can build forms from /categories | One extra join, values stored as text |

We're going with C. The service checks that each value belongs to the vendor's category, required ones are filled, and the value matches data_type.

### package_attribute_value
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| package_id | BIGINT | FK vendor_package |
| attribute_id | BIGINT | FK category_attribute, unique per package |
| attr_value | VARCHAR(255) | |

### Example fields
| Category | Fields |
|---|---|
| Reception hall | max_guests*, table_count*, chair_count*, menu_included |
| Photographer | coverage_hours*, photo_count, album_included, pre_shoot_included |
| Videographer | coverage_hours*, video_minutes, drone_included |
| Caterer | plates_included*, menu_items |
| Wedding astrologer | horoscope_matching, auspicious_times, consultation_mode |

\* required. The rest of the categories get their fields in the SMW-60 seed data. The hall's table_count and chair_count are used for the couple's tables and chairs card. Caterers use one total price plus plates_included.

## 4. Rules

| Rule | How it's stored | How it's checked |
|---|---|---|
| Free 3 / Pro 6 packages | Count of the vendor's public, not deleted packages (drafts and unpublished included) | On create, over the limit gives 400 |
| Plan and limit | Owned by the subscription module | Vendor module asks a small interface for the limit. Sprint 1 implementation returns 3 for everyone |
| Pro expired | Nothing extra stored | Only the first 3 public packages by display_order are shown, the rest are hidden until renewal |
| Private package for one couple | visibility PRIVATE + custom_for_couple_id | Not counted in the limit, not in the public API, only that couple sees it |
| Max 2 edits a month | package_edit row per edit | Per package, per calendar month. Before editing, count this month's rows, 2 or more gives 400. Publish/unpublish and private package edits don't count |
| Confirmed booking | locked = true, set by the booking module later | Edit or delete on a locked package gives 400. Unpublish and republish are allowed |
| Advance 10 to 20% | advance_percent | @Min(10) @Max(20) on the DTO + DB check |
| Can't change category | vendor.category_id | updatable = false, not in the update DTO |
| Location is a district | vendor.district | Java enum, stored as a string |

Districts: Ampara, Anuradhapura, Badulla, Batticaloa, Colombo, Galle, Gampaha, Hambantota, Jaffna, Kalutara, Kandy, Kegalle, Kilinochchi, Kurunegala, Mannar, Matale, Matara, Monaragala, Mullaitivu, Nuwara Eliya, Polonnaruwa, Puttalam, Ratnapura, Trincomalee, Vavuniya.

## 5. Package statuses

| Status | Meaning | Who sees it | Can be booked |
|---|---|---|---|
| DRAFT | Still being set up | Vendor | No |
| PUBLISHED | Live | Everyone (public) or the one couple (private) | Yes |
| UNPUBLISHED | Taken down by the vendor | Vendor | No new bookings, old ones stay |

Deleting sets deleted_at, and only works if the package isn't locked. The public API only returns public, published, not deleted packages of approved vendors.

## 6. Decisions (LP, 24 Nov)

- Edit limit is per package per calendar month. Publish/unpublish and private package edits don't count.
- All non-deleted public packages count toward 3 / 6, including drafts and unpublished.
- When Pro expires, the first 3 by display_order stay visible.
- Subscription module owns the plan. Sprint 1: everyone is Free (3).
- Vendor migration comes after the users migration from SMW-52 is merged.
- Category list and fields are ok.
- Portfolio is Sprint 2. Mock data in SMW-57.
- Directory date filter is UI and mock data only for now.
- Packages are soft deleted.
- Locked packages can be unpublished and republished, never edited or deleted.
- A vendor with upcoming confirmed bookings can't delete their profile.
- One total price per package for Sprint 1.