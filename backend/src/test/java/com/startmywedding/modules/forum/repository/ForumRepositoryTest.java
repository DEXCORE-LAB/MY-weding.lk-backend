package com.startmywedding.modules.forum.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

import com.startmywedding.common.config.MongoConfig;
import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;

// Forum documents in a throwaway Mongo (skipped if Docker isn't running)
@DataMongoTest
@Import(MongoConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class ForumRepositoryTest {

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8.0");

    @Autowired
    private ForumPostRepository postRepository;

    @Autowired
    private ForumCommentRepository commentRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void clean() {
        commentRepository.deleteAll();
        postRepository.deleteAll();
    }

    @Test
    void postIsSavedInForumPostsWithAuditDatesAndEnumsAsStrings() {
        ForumPost saved = postRepository.save(post("Poruwa timing", ForumCategory.COUPLE_DISCUSSIONS));

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();

        // Look at the raw stored JSON, not the mapped class
        Document raw = mongoTemplate.getCollection("forum_posts").find().first();
        assertThat(raw).isNotNull();
        assertThat(raw.get("title")).isEqualTo("Poruwa timing");
        assertThat(raw.get("category")).isEqualTo("COUPLE_DISCUSSIONS");
        assertThat(raw.get("authorRole")).isEqualTo("COUPLE");
        assertThat(raw.get("authorId")).isEqualTo(7L);
        assertThat(raw.get("authorName")).isEqualTo("Demo Couple");
        assertThat(raw.get("replyCount")).isEqualTo(2);
        assertThat(raw.get("voteScore")).isEqualTo(-1);

        ForumPost found = postRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getCategory()).isEqualTo(ForumCategory.COUPLE_DISCUSSIONS);
        assertThat(found.getAuthorRole()).isEqualTo(ForumAuthorRole.COUPLE);
    }

    @Test
    void commentsAreSavedInForumCommentsAndPagedPerPost() throws InterruptedException {
        ForumPost first = postRepository.save(post("First", ForumCategory.COMMON_QUERIES));
        ForumPost other = postRepository.save(post("Other", ForumCategory.COMMON_QUERIES));
        commentRepository.save(comment(first.getId(), "one"));
        // Mongo dates are in milliseconds; keep the order clear
        Thread.sleep(5);
        commentRepository.save(comment(first.getId(), "two"));
        Thread.sleep(5);
        commentRepository.save(comment(first.getId(), "three"));
        commentRepository.save(comment(other.getId(), "not mine"));

        assertThat(mongoTemplate.getCollection("forum_comments").countDocuments()).isEqualTo(4);

        Sort oldestFirst = Sort.by("createdAt").ascending().and(Sort.by("id"));
        Page<ForumComment> page = commentRepository.findByPostId(first.getId(), PageRequest.of(0, 2, oldestFirst));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.getContent()).extracting(ForumComment::getBody).containsExactly("one", "two");
        assertThat(page.getContent().get(0).getAuthorRole()).isEqualTo(ForumAuthorRole.VENDOR);
    }

    @Test
    void indexesFromTheAnnotationsExist() {
        List<String> postIndexes = names(mongoTemplate.indexOps(ForumPost.class).getIndexInfo());
        List<String> commentIndexes = names(mongoTemplate.indexOps(ForumComment.class).getIndexInfo());

        assertThat(postIndexes).contains("category_created_idx", "created_idx", "author_created_idx");
        assertThat(commentIndexes).contains("post_created_idx");
    }

    private static List<String> names(List<IndexInfo> indexes) {
        return indexes.stream().map(IndexInfo::getName).toList();
    }

    private static ForumPost post(String title, ForumCategory category) {
        ForumPost post = new ForumPost();
        post.setTitle(title);
        post.setBody("Body of " + title);
        post.setCategory(category);
        post.setAuthorId(7L);
        post.setAuthorName("Demo Couple");
        post.setAuthorRole(ForumAuthorRole.COUPLE);
        post.setReplyCount(2);
        post.setVoteScore(-1);
        return post;
    }

    private static ForumComment comment(String postId, String body) {
        ForumComment comment = new ForumComment();
        comment.setPostId(postId);
        comment.setBody(body);
        comment.setAuthorId(9L);
        comment.setAuthorName("Demo Vendor 01");
        comment.setAuthorRole(ForumAuthorRole.VENDOR);
        return comment;
    }
}
