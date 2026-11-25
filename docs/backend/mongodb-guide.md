# MongoDB guide for the backend

A short guide for anyone who needs to store data in MongoDB. Written for SMW-81.

## MongoDB or MySQL?

Most of our data lives in **MySQL**. Use MySQL when the data is relational: it has
foreign keys, needs joins, or needs transactions (users, vendors, bookings, payments,
tasks, guests...).

Only three modules use **MongoDB**: `forum`, `planner` and `notification`. Their data
is document-shaped: a forum post with its comments and tags, an AI planner session
with its messages, a notification. These don't need joins and their shape can change.

If you're not sure, it's MySQL. Ask before putting a new module on Mongo.

Owners: `forum` (posts, comments, reviews) and `planner` are Member 5's. `notification`
also uses Mongo, but it is not owned by Member 5 in Sprint 1.

## Where the files go

```
modules/<module>/
├── document/     your Mongo classes (instead of entity/)
└── repository/   your MongoRepository interfaces
```

Example: `modules/forum/document/ForumPost.java` and
`modules/forum/repository/ForumPostRepository.java`.

## Writing a document

1. Extend `BaseDocument` (in `common/entity`). It gives you `id` (a String),
   `createdAt` and `updatedAt`. Spring fills the dates in for you on save.
2. Put `@Document(collection = "...")` on the class.
3. Don't add your own `id`, `createdAt` or `updatedAt` fields.

### Collection naming rule (agreed in the SMW-81 review)

- lowercase `snake_case`, plural
- module name first: `forum_posts`, `forum_comments`, `planner_sessions`
- if the noun is the module name itself, just use the plural: `notifications`
  (not `notification_notifications`)

This keeps each module's collections next to each other in MongoDB Compass.

## Repositories

```java
public interface ForumPostRepository extends MongoRepository<ForumPost, String> { }
```

The id type is always `String`. You don't need any extra config: Spring sees a
`MongoRepository` and sends it to MongoDB, and a `JpaRepository` goes to MySQL.
That's why the startup log says "entering strict repository configuration mode".
It's normal, not a warning.

## Linking to MySQL data

Users, vendors and so on live in MySQL. To point at one from a document, just store
its MySQL id as a `Long` field, for example `authorId`. There are no JPA relations
(`@ManyToOne` etc.) across the two databases, and no foreign keys, so check that the id
exists through the owning module's service before saving.

Also: `@Transactional` only covers MySQL. A Mongo save won't roll back if a MySQL
change fails in the same method.

## Indexes

Put `@Indexed` on a field, or `@CompoundIndex` on the class for a multi-field index.
They're created automatically when the app starts (`spring.data.mongodb.auto-index-creation=true`).
There is **no Flyway for Mongo**. Collections are created on the first insert.

One catch: if you change or remove an index annotation, the old index is not
dropped. Drop it yourself in Compass.

**Before deployment: review auto index creation.** It's on in every profile today,
including prod. Building indexes on a big collection at startup can be slow, so we
should decide before going live whether prod keeps it on.

## Gotcha: don't set the id yourself

Leave `id` null before the first save. Spring only treats a document as new when
its id is null. If you set an id yourself, `createdAt` is not filled in.

## Example

```java
package com.startmywedding.modules.forum.document;

// Example only, not the agreed forum design
@Getter
@Setter
@Document(collection = "forum_posts")
@CompoundIndex(name = "author_created_idx", def = "{'authorId': 1, 'createdAt': -1}")
public class ForumPost extends BaseDocument {

    // MySQL user id, not a relation
    private Long authorId;

    private String title;
    private String body;

    @Indexed
    private String topic;

    private List<String> tags = new ArrayList<>();
}
```

```java
package com.startmywedding.modules.forum.repository;

public interface ForumPostRepository extends MongoRepository<ForumPost, String> {

    Page<ForumPost> findByAuthorId(Long authorId, Pageable pageable);

    List<ForumPost> findByTopicOrderByCreatedAtDesc(String topic);
}
```

## Testing

Copy the pattern from
`backend/src/test/java/com/startmywedding/common/entity/BaseDocumentAuditingTest.java`:

- `@DataMongoTest` starts only the Mongo part of the app (no web, security or MySQL).
  In Boot 4 it's in `org.springframework.boot.data.mongodb.test.autoconfigure`.
- `@Import(MongoConfig.class)` turns auditing on. Without it `createdAt` stays null.
- A Testcontainers `MongoDBContainer("mongo:8.0")` with `@ServiceConnection` gives each
  test run its own throwaway MongoDB, so tests never touch the docker-compose database.
- `@Testcontainers(disabledWithoutDocker = true)`: without Docker running, the test is
  skipped instead of failing. Start Docker Desktop if you want it to run.

## Troubleshooting

**"MongoDB password is not set. Add MONGO_ROOT_PASSWORD to your .env file."** The app
stops at startup when `MONGO_ROOT_PASSWORD` is missing from the root `.env`. There's no
default on purpose. Add it with the same value docker-compose uses.

**"Authentication failed" when running the app from VS Code or `mvnw`, but the app
works in Docker.** Check whether MongoDB is also installed on Windows as a service
(it often comes with Compass). It takes `localhost:27017` before Docker does, and it
doesn't have our `root` user. Check with PowerShell:

```powershell
Get-NetTCPConnection -LocalPort 27017 -State Listen | Select-Object LocalAddress, OwningProcess
Get-Service *mongo*
```

If you see a `mongod` process or a running `MongoDB` service, that's the cause.
