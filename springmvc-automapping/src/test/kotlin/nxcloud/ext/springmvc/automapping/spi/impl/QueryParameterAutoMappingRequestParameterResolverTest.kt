package nxcloud.ext.springmvc.automapping.spi.impl

import nxcloud.ext.springmvc.automapping.spring.AutoMappingRequestParameterTypeBinding
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.MethodParameter
import org.springframework.core.convert.ConversionFailedException
import org.springframework.core.convert.ConversionService
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.format.support.DefaultFormattingConversionService
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.servlet.HandlerMapping
import java.time.LocalDate

class QueryParameterAutoMappingRequestParameterResolverTest {

    private val methodParameter = MethodParameter(
        SampleContract::class.java.getDeclaredMethod("query"),
        -1,
    )

    @Test
    fun `binds generic List Long from repeated and comma-separated query parameters`() {
        val repeated = resolve<CollectionInput> {
            addParameter("searchAfter", "1789344000000", "480729185187278848")
            addParameter("pageSize", "50")
        }
        assertEquals(listOf(1_789_344_000_000L, 480_729_185_187_278_848L), repeated.searchAfter)
        // 验证元素运行时确实为 Long 而非擦除泛型后的 String
        assertEquals(listOf(1_789_344_000_001L, 480_729_185_187_278_849L), repeated.searchAfter!!.map { it + 1L })
        assertEquals(50, repeated.pageSize)

        val commaSeparated = resolve<CollectionInput> {
            addParameter("searchAfter", "1789344000000, 480729185187278848")
        }
        assertEquals(listOf(1_789_344_000_000L, 480_729_185_187_278_848L), commaSeparated.searchAfter)
    }

    @Test
    fun `keeps omitted collection null and binds empty string as empty collection`() {
        val omitted = resolve<CollectionInput> {
            addParameter("pageSize", "20")
        }
        assertNull(omitted.searchAfter)

        val empty = resolve<CollectionInput> {
            addParameter("searchAfter", "")
        }
        assertEquals(emptyList<Long>(), empty.searchAfter)
    }

    @Test
    fun `binds Set and enum collections and propagates element conversion failure`() {
        val bound = resolve<CollectionInput> {
            addParameter("tagSet", "30", "10", "30", "20")
            addParameter("statuses", "ACTIVE,DISABLED")
        }
        assertEquals(listOf(30L, 10L, 20L), bound.tagSet?.toList())
        assertEquals(listOf(SampleStatus.ACTIVE, SampleStatus.DISABLED), bound.statuses)

        val ex = assertThrows(ConversionFailedException::class.java) {
            resolve<CollectionInput> {
                addParameter("statuses", "INVALID_STATUS")
            }
        }
        assertEquals(SampleStatus::class.java, ex.targetType.type)
        assertEquals("INVALID_STATUS", ex.value)
    }

    @Test
    fun `binds typed Object array, boxed Long array, and primitive LongArray`() {
        val repeated = resolve<ArrayInput> {
            addParameter("anyTags", "10", "20")
            addParameter("boxedIds", "100", "200")
            addParameter("primitiveIds", "300", "400")
        }
        assertEquals(Array<Any>::class.java, repeated.anyTags!!.javaClass)
        repeated.anyTags!![0] = 999L
        assertEquals(999L, repeated.anyTags!![0])
        assertArrayEquals(arrayOf(100L, 200L), repeated.boxedIds)
        assertArrayEquals(longArrayOf(300L, 400L), repeated.primitiveIds)

        val commaSeparated = resolve<ArrayInput> {
            addParameter("boxedIds", "100,200")
            addParameter("primitiveIds", "300,400")
        }
        assertArrayEquals(arrayOf(100L, 200L), commaSeparated.boxedIds)
        assertArrayEquals(longArrayOf(300L, 400L), commaSeparated.primitiveIds)
    }

    @Test
    fun `honors field format annotations and ignores static companion fields`() {
        val originalCompanion = CollectionInput.Companion
        val bound = resolve<CollectionInput> {
            addParameter("Companion", "malicious")
            addParameter("createdDate", "2026-11-30")
        }

        assertSame(originalCompanion, CollectionInput.Companion)
        assertEquals(LocalDate.of(2026, 11, 30), bound.createdDate)
    }

    private inline fun <reified T : Any> resolve(
        noinline configure: MockHttpServletRequest.() -> Unit,
    ): T {
        return AnnotationConfigApplicationContext(TestConfig::class.java).use { context ->
            val resolver = context.getBean(QueryParameterAutoMappingRequestParameterResolver::class.java)
            val request = MockHttpServletRequest("GET", "/query").apply {
                setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "")
                configure()
            }
            resolver.resolveParameter(methodParameter, T::class.java, ServletWebRequest(request)) as T
        }
    }

    @Configuration
    open class TestConfig {

        @Bean
        open fun conversionService(): ConversionService = DefaultFormattingConversionService()

        @Bean
        open fun autoMappingRequestParameterTypeBinding(): AutoMappingRequestParameterTypeBinding {
            return AutoMappingRequestParameterTypeBinding()
        }

        @Bean
        open fun queryParameterAutoMappingRequestParameterResolver(): QueryParameterAutoMappingRequestParameterResolver {
            return QueryParameterAutoMappingRequestParameterResolver()
        }
    }

    private interface SampleContract {
        fun query()
    }

    enum class SampleStatus {
        ACTIVE,
        DISABLED,
    }

    class CollectionInput {
        var searchAfter: List<Long>? = null
        var tagSet: Set<Long>? = null
        var statuses: List<SampleStatus>? = null
        var pageSize: Int = 20

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        var createdDate: LocalDate? = null

        companion object {
            const val TAG = "collection-input"
        }
    }

    class ArrayInput {
        var anyTags: Array<Any>? = null
        var boxedIds: Array<Long>? = null
        var primitiveIds: LongArray? = null
    }
}
