package com.lesofn.archforge.cms.internal.service

import com.lesofn.archforge.cms.internal.dao.CmsArticleRepository
import com.lesofn.archforge.cms.internal.dao.CmsCategoryRepository
import com.lesofn.archforge.cms.api.domain.CmsArticle
import com.lesofn.archforge.cms.api.domain.CmsCategory
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus
import com.lesofn.archforge.cms.api.errors.CmsErrorCode
import com.lesofn.archforge.cms.api.errors.CmsException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import spock.lang.Specification

class CmsArticleServiceSpec extends Specification {

    CmsArticleRepository articleRepository = Mock()
    CmsCategoryRepository categoryRepository = Mock()
    CmsArticleServiceImpl service = new CmsArticleServiceImpl(articleRepository, categoryRepository)

    def "create persists draft after validating non-deleted category"() {
        given:
        def article = new CmsArticle(id: null, categoryId: 2L, title: "t", slug: "s", content: "c", status: CmsArticleStatus.DRAFT)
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
        def article = new CmsArticle(id: null, categoryId: 2L, title: "t", slug: "dup", content: "c", status: CmsArticleStatus.DRAFT)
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
        def article = new CmsArticle(id: 1L, categoryId: 2L, title: "t", slug: "s", content: "c", status: CmsArticleStatus.DRAFT)
        articleRepository.findByIdAndDeletedFalse(1L) >> Optional.of(article)
        articleRepository.save(_) >> { CmsArticle saved -> saved }

        when:
        def published = service.publish(1L)

        then:
        published.status == CmsArticleStatus.PUBLISHED

        when:
        def offline = service.offline(1L)

        then:
        offline.status == CmsArticleStatus.OFFLINE

        when:
        def republished = service.publish(1L)

        then:
        republished.status == CmsArticleStatus.PUBLISHED
    }

    def "update preserves existing status and sanitizes content"() {
        given:
        def existing = new CmsArticle(id: 5L, categoryId: 2L, title: "old", slug: "s", content: "old", status: CmsArticleStatus.DRAFT)
        def incoming = new CmsArticle(id: 5L, categoryId: 2L, title: "new", slug: "s", content: "<p>ok</p><script>x()</script>", status: CmsArticleStatus.PUBLISHED)
        articleRepository.findByIdAndDeletedFalse(5L) >> Optional.of(existing)
        categoryRepository.findByIdAndDeletedFalse(2L) >> Optional.of(new CmsCategory())
        articleRepository.findBySlugAndDeletedFalse("s") >> Optional.empty()
        articleRepository.saveAndFlush(_) >> { CmsArticle saved -> saved }

        when:
        def updated = service.update(incoming)

        then:
        updated.status == CmsArticleStatus.DRAFT
        updated.content == "<p>ok</p>"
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
        def article = new CmsArticle(id: 3L, categoryId: 4L, title: "t", slug: "hidden-cat", content: "c", status: CmsArticleStatus.PUBLISHED)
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
