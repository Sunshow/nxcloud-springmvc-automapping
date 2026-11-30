package nxcloud.ext.springmvc.automapping.spi.impl

import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.servlet.http.HttpServletRequest
import nxcloud.ext.springmvc.automapping.spi.AutoMappingFieldArgumentResolver
import nxcloud.ext.springmvc.automapping.spi.AutoMappingRequestParameterResolver
import nxcloud.ext.springmvc.automapping.spring.AutoMappingRequestParameterTypeBinding
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Lazy
import org.springframework.core.MethodParameter
import org.springframework.core.convert.ConversionService
import org.springframework.core.convert.TypeDescriptor
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.context.request.RequestAttributes
import org.springframework.web.servlet.HandlerMapping
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Arrays

class QueryParameterAutoMappingRequestParameterResolver : AutoMappingRequestParameterResolver {

    private val logger = KotlinLogging.logger {}

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @Lazy
    @Autowired
    private lateinit var conversionService: ConversionService

    @Autowired
    private lateinit var autoMappingRequestParameterTypeBinding: AutoMappingRequestParameterTypeBinding

    @Autowired(required = false)
    private var fieldArgumentResolverList: List<AutoMappingFieldArgumentResolver>? = null

    override fun isSupported(
        parameter: MethodParameter,
        resolvedParameterType: Class<*>,
        webRequest: NativeWebRequest
    ): Boolean {
        val servletRequest = webRequest.getNativeRequest(HttpServletRequest::class.java)!!

        return servletRequest.method.uppercase() == "GET"
                || (
                servletRequest.method.uppercase() == "POST"
                        && (
                        servletRequest.contentType.isNullOrBlank()
                                || servletRequest.contentType!!.startsWith("application/x-www-form-urlencoded")
                        )
                )
    }

    override fun resolveParameter(
        parameter: MethodParameter,
        resolvedParameterType: Class<*>,
        webRequest: NativeWebRequest
    ): Any? {
        val servletRequest = webRequest.getNativeRequest(HttpServletRequest::class.java)!!

        // 默认调用空构造函数创建实例
        val parameterObj = resolvedParameterType.getDeclaredConstructor().newInstance()

        // 填充属性
        val parameters = servletRequest.parameterMap.toMutableMap()
        // 如果有对象中的部分参数被设置成路径参数需要一块填充
        val pattern = webRequest.getAttribute(
            HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
            RequestAttributes.SCOPE_REQUEST
        ) as String
        autoMappingRequestParameterTypeBinding.getPathVariableNames(parameter.method!!, pattern)
            ?.also {
                @Suppress("UNCHECKED_CAST")
                val uriTemplateVars = webRequest.getAttribute(
                    HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST
                ) as Map<String, String>
                // 合并到需要被填充的属性
                it.forEach { key ->
                    parameters[key] = arrayOf(uriTemplateVars[key]!!)
                }
            }

        resolvedParameterType.declaredFields
            .onEach { field ->
                if (Modifier.isStatic(field.modifiers) || field.isSynthetic) {
                    return@onEach
                }

                val fieldName = field.name
                if (parameters.containsKey(fieldName)) {
                    val value = parameters[fieldName] ?: return@onEach
                    // 请求参数有值 则填充
                    field.isAccessible = true

                    val isMultiValueTarget =
                        field.type.isArray || Collection::class.java.isAssignableFrom(field.type)
                    if (!isMultiValueTarget && value.isEmpty()) {
                        return@onEach
                    }

                    field.set(parameterObj, convertFieldValue(field, value, isMultiValueTarget))
                } else {
                    // 请求参数中未包含同名属性, 尝试是否自定义解析
                    fieldArgumentResolverList
                        ?.firstOrNull {
                            it.supportsParameter(field, parameterObj, parameter, resolvedParameterType, webRequest)
                        }
                        ?.resolveArgument(field, parameterObj, parameter, resolvedParameterType, webRequest)
                        ?.apply {
                            field.isAccessible = true
                            field.set(parameterObj, this)
                        }
                }
            }

        return parameterObj
    }

    private fun convertFieldValue(
        field: Field,
        value: Array<String>,
        isMultiValueTarget: Boolean,
    ): Any? {
        val targetType = TypeDescriptor(field)
        if (!isMultiValueTarget) {
            return conversionService.convert(value[0], STRING_TYPE_DESCRIPTOR, targetType)
        }

        val converted = if (value.size == 1) {
            conversionService.convert(value[0], STRING_TYPE_DESCRIPTOR, targetType)
        } else {
            conversionService.convert(value, STRING_ARRAY_TYPE_DESCRIPTOR, targetType)
        }

        // 当字段声明为 Array<Any> (Object[]) 且转换器因数组协变直接透传 String[] 时，复制为真实 Object[] 避免 ArrayStoreException
        if (field.type == Array<Any>::class.java && converted is Array<*> && converted.javaClass != Array<Any>::class.java) {
            return Arrays.copyOf(converted, converted.size, Array<Any>::class.java)
        }
        return converted
    }

    companion object {
        private val STRING_TYPE_DESCRIPTOR = TypeDescriptor.valueOf(String::class.java)
        private val STRING_ARRAY_TYPE_DESCRIPTOR = TypeDescriptor.valueOf(Array<String>::class.java)
    }

}
