package com.lesofn.archforge.cms.internal.service

import com.lesofn.archforge.cms.internal.dao.CmsArticleRepository
import com.lesofn.archforge.cms.internal.dao.CmsCategoryRepository
import com.lesofn.archforge.cms.api.domain.CmsArticle
import com.lesofn.archforge.cms.api.domain.CmsCategory
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus
import com.lesofn.archforge.cms.api.errors.CmsErrorCode
import com.lesofn.archforge.cms.api.errors.CmsException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import spock.lang.Specification

import java.time.LocalDateTime

import static com.lesofn.archforge.cms.testing.ArticleTestBuilder.anArticle

class CmsArticleServiceSpec extends Specification {

    CmsArticleRepository articleRepository = Mock()
    CmsCategoryRepository categoryRepository = Mock()
    CmsArticleServiceImpl service = new CmsArticleServiceImpl(articleRepository, categoryRepository)

    def "create persists draft after validating non-deleted category"() {
        given:
        def article = new CmsArticle(id: null, categoryId: 2L, title: "t", slug: "s", content: "c")
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse("s") >> Optional.empty()
        articleRepository.saveAndFlush(_) >> { CmsArticle saved -> saved.setId(9L); saved }

        when:
        def created = service.create(article)

        then:
        created.id == 9L
        created.status == CmsArticleStatus.DRAFT
    }

    def "create converts concurrent unique constraint failure into SLUG_EXISTS"() {
        given:
        def article = new CmsArticle(id: null, categoryId: 2L, title: "t", slug: "dup", content: "c")
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse("dup") >> Optional.empty()
        articleRepository.saveAndFlush(_) >> { throw new DataIntegrityViolationException("duplicate key") }

        when:
        service.create(article)

        then:
        def ex = thrown(CmsException)
        ex.errorInfo.code == CmsErrorCode.SLUG_EXISTS.code
    }

    def "publish and offline follow the article state machine"() {
        given:
        def article = new CmsArticle(id: 1L, categoryId: 2L, title: "t", slug: "s", content: "c")
        articleRepository.findByIdAndDeletedFalse(1L) >> Optional.of(article)
        articleRepository.save(_) >> { CmsArticle saved -> saved }

        when:
        def published = service.publish(1L, article.version)

        then:
        published.status == CmsArticleStatus.PUBLISHED

        when:
        def offline = service.offline(1L)

        then:
        offline.status == CmsArticleStatus.OFFLINE

        when:
        def republished = service.publish(1L, offline.version)

        then:
        republished.status == CmsArticleStatus.PUBLISHED
    }

    def "publishing a stale version is a conflict and leaves the article unchanged"() {
        given:
        def article = anArticle().withId(1L).withCategoryId(2L).withSlug("s").build()
        articleRepository.findByIdAndDeletedFalse(1L) >> Optional.of(article)

        when:
        service.publish(1L, article.version + 1L)

        then:
        def e = thrown(CmsException)
        e.errorInfo.code == CmsErrorCode.ARTICLE_VERSION_CONFLICT.code
        article.status == CmsArticleStatus.DRAFT
        0 * articleRepository.save(_)
    }

    def "update preserves existing status and sanitizes content"() {
        given:
        def existing = anArticle().withId(5L).withCategoryId(2L).withSlug("s").published().build()
        def incoming = new CmsArticle(id: 5L, categoryId: 2L, title: "new", slug: "s", content: "<p>ok</p><script>x()</script>")
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(existing)
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse("s") >> Optional.empty()
        articleRepository.saveAndFlush(_) >> { CmsArticle saved -> saved }

        when:
        def updated = service.update(incoming, 0L)

        then:
        updated.status == CmsArticleStatus.PUBLISHED
        updated.title == "new"
        updated.content == "<p>ok</p>"
    }

    def "an update from a stale editor is a conflict and changes nothing"() {
        given:
        def existing = anArticle().withId(5L).withTitle("old").build()
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(existing)

        when:
        service.update(anArticle().withId(5L).withTitle("new").build(), 7L)

        then:
        def e = thrown(CmsException)
        e.errorInfo.code == CmsErrorCode.ARTICLE_VERSION_CONFLICT.code
        existing.title == "old"
        0 * articleRepository.saveAndFlush(_)
    }

    def "a save that loses the race is a conflict"() {
        given:
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(anArticle().withId(5L).withCategoryId(2L).build())
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse(_) >> Optional.empty()
        articleRepository.saveAndFlush(_) >> { throw new OptimisticLockingFailureException("stale") }

        when:
        service.update(anArticle().withId(5L).withCategoryId(2L).build(), 0L)

        then:
        def e = thrown(CmsException)
        e.errorInfo.code == CmsErrorCode.ARTICLE_VERSION_CONFLICT.code
    }

    def "a reviewer rejects a draft with a reason, and editing it sends it back to review"() {
        given:
        def article = anArticle().withId(5L).withCategoryId(2L).withSlug("s").build()
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(article)
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse("s") >> Optional.empty()
        articleRepository.save(_) >> { CmsArticle saved -> saved }
        articleRepository.saveAndFlush(_) >> { CmsArticle saved -> saved }

        when:
        service.reject(5L, "too short")

        then:
        article.status == CmsArticleStatus.REJECTED
        article.rejectReason == "too short"

        when:
        service.update(anArticle().withId(5L).withCategoryId(2L).withSlug("s").build(), 0L)

        then:
        article.status == CmsArticleStatus.DRAFT
        article.rejectReason == null
    }

    def "only a draft can be rejected or scheduled"() {
        given:
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(anArticle().withId(5L).published().build())

        when:
        action.call(service)

        then:
        def e = thrown(CmsException)
        e.errorInfo.code == CmsErrorCode.STATUS_TRANSITION_INVALID.code

        where:
        action << [
                { CmsArticleServiceImpl s -> s.reject(5L, "late") },
                { CmsArticleServiceImpl s -> s.schedule(5L, LocalDateTime.now().plusDays(1)) }
        ]
    }

    def "publishDue publishes the drafts that are due and clears their schedule"() {
        given:
        def now = LocalDateTime.of(2026, 12, 24, 9, 0)
        def due = anArticle().withId(1L).scheduledAt(now.minusMinutes(1)).build()
        articleRepository.findByStatusAndScheduledPublishTimeLessThanEqualAndDeletedFalse(CmsArticleStatus.DRAFT, now) >> [due]

        when:
        def published = service.publishDue(now)

        then:
        published == 1
        due.status == CmsArticleStatus.PUBLISHED
        due.publishTime != null
        due.scheduledPublishTime == null
        1 * articleRepository.saveAll([due])
    }

    def "an author revises their own draft; the slug stays and someone else's article reads as missing"() {
        given:
        def mine = anArticle().withId(5L).withAuthorId(7L).withCategoryId(2L).withSlug("kept").build()
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(mine)
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse("kept") >> Optional.of(mine)
        articleRepository.saveAndFlush(_) >> { CmsArticle saved -> saved }

        when:
        def revised = service.reviseByAuthor(7L, new CmsArticle(id: 5L, categoryId: 2L, title: "better", slug: "hijack", content: "c"), 0L)

        then:
        revised.title == "better"
        revised.slug == "kept"

        when:
        service.reviseByAuthor(8L, new CmsArticle(id: 5L, categoryId: 2L, title: "x", content: "c"), 0L)

        then:
        def e = thrown(CmsException)
        e.errorInfo.code == CmsErrorCode.ARTICLE_NOT_FOUND.code
    }

    def "an author revision cancels a scheduled publish so the changed text is not published unreviewed"() {
        given:
        def mine = anArticle().withId(5L).withAuthorId(7L).withCategoryId(2L).withSlug("kept")
                .scheduledAt(LocalDateTime.now().plusDays(1)).build()
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(mine)
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse("kept") >> Optional.of(mine)
        articleRepository.saveAndFlush(_) >> { CmsArticle saved -> saved }

        when:
        def revised = service.reviseByAuthor(7L, new CmsArticle(id: 5L, categoryId: 2L,
                title: "changed", slug: "hijack", content: "c"), 0L)

        then:
        revised.scheduledPublishTime == null
        revised.status == CmsArticleStatus.DRAFT
    }

    def "an author cannot change or delete an article once it is published"() {
        given:
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(anArticle().withId(5L).withAuthorId(7L).published().build())

        when:
        action.call(service)

        then:
        def e = thrown(CmsException)
        e.errorInfo.code == CmsErrorCode.ARTICLE_NOT_EDITABLE.code
        0 * articleRepository.save(_)
        0 * articleRepository.saveAndFlush(_)

        where:
        action << [
                { CmsArticleServiceImpl s -> s.reviseByAuthor(7L, new CmsArticle(id: 5L, categoryId: 2L, title: "x", content: "c"), 0L) },
                { CmsArticleServiceImpl s -> s.deleteByAuthor(7L, 5L) }
        ]
    }

    def "an author deletes their own draft softly"() {
        given:
        def mine = anArticle().withId(5L).withAuthorId(7L).build()
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(mine)

        when:
        service.deleteByAuthor(7L, 5L)

        then:
        mine.deleted == true
        1 * articleRepository.save(mine)
    }

    def "delete soft-deletes article instead of physical removal"() {
        given:
        def article = new CmsArticle(id: 10L, categoryId: 2L, title: "t", slug: "s", content: "c")
        articleRepository.findByIdAndDeletedFalse(10L) >> Optional.of(article)

        when:
        service.delete(10L)

        then:
        article.deleted == true
        1 * articleRepository.save(article)
        0 * articleRepository.delete(_)
    }

    def "delete missing article throws"() {
        given:
        articleRepository.findByIdAndDeletedFalse(88L) >> Optional.empty()

        when:
        service.delete(88L)

        then:
        thrown(CmsException)
    }

    def "findPublishedBySlug hides articles whose category is hidden"() {
        given:
        def article = anArticle().withId(3L).withCategoryId(4L).withSlug("hidden-cat").published().build()
        def hiddenCategory = new CmsCategory(id: 4L, name: "Hidden", slug: "hidden", status: 0)
        articleRepository.findBySlugAndStatusAndDeletedFalse("hidden-cat", CmsArticleStatus.PUBLISHED) >> Optional.of(article)
        categoryRepository.findByIdAndDeletedFalse(4L) >> Optional.of(hiddenCategory)

        expect:
        service.findPublishedBySlug("hidden-cat").isEmpty()
    }

    def "pagePublished delegates to repository"() {
        given:
        def pageable = PageRequest.of(0, 10)
        articleRepository.findAll(_, pageable) >> new PageImpl<CmsArticle>([])

        expect:
        service.pagePublished(pageable, null, null).totalElements == 0
    }

    def "escapeLike neutralizes wildcard characters"() {
        expect:
        CmsArticleServiceImpl.escapeLike("a%b_c\\d") == "a\\%b\\_c\\\\d"
    }
}
