# NXCloud SpringMVC AutoMapping - Agent Knowledge Base

## 项目概述
这是一个 Spring Boot 快速开发框架，通过 Contract 接口约定自动注册 Spring MVC 请求映射，省去手动定义 Controller 的过程。

## 技术栈
- Kotlin 2.1.0
- Spring Boot 3.5.10
- Gradle 8.14
- Java 17 (target)

## 项目结构
```
nxcloud-springmvc-automapping/
├── springmvc-automapping-base/     # 基础注解定义
├── springmvc-automapping/          # 核心实现
├── ext-spring-boot-starter-.../    # Spring Boot 自动配置
└── sample/                         # 示例项目
```

## 核心组件

### 注解 (springmvc-automapping-base)
- `@AutoMappingContract` - 标记接口方法为自动映射端点，`methods` 可同时声明多个 HTTP 方法
- `@AutoMappingBean` - 标记 Bean 接口支持自动映射

### 核心类 (springmvc-automapping)
- `AutoMappingRequestParameterTypeBinding` - 请求参数类型绑定管理，维护方法与参数类型的映射缓存
- `AutoMappingContractRegistrar` - Contract 接口解析与注册
- `AutoMappingRequestHandlerRegistrar` - Bean 方法自动注册处理器
- `AutoMappingHandlerMethodArgumentResolver` - 参数解析器

### 参数解析器 (spi/impl)
- `JacksonAutoMappingRequestParameterResolver` - JSON Body 解析
- `QueryParameterAutoMappingRequestParameterResolver` - Query/Form 参数解析（基于 `TypeDescriptor(field)` 支持标量、真实类型数组及泛型 `List`/`Set`/`Collection` 的重复同名或逗号分隔参数绑定）
- `PathVariableAutoMappingRequestParameterResolver` - 路径变量解析

## 关键实现细节

### 缓存结构 (AutoMappingRequestParameterTypeBinding)
使用 `ConcurrentHashMap` 保证线程安全：
- `originalBindingCache` - 原始方法参数类型映射
- `bindingCache` - 转换后的参数类型映射
- `declaringMethodCache` - 声明处方法缓存
- `pathVariableCache` - 路径变量缓存 (pattern -> 变量名集合)

### getBridgedMethod 多重回退策略
1. 优先：`RequestContextHolder.getRequestAttributes()` 获取 `HandlerMethod`
2. 回退：通过 `this$0` 反射获取 (兼容旧版本)
3. 最终：`parameter.method!!` (保底)

### 路径变量正则
```kotlin
"""\{([^:}]+)(?::[^}]*)?\}""".toRegex()
```
支持带约束的路径变量如 `{id:\d+}`

### HTTP 请求方法
- `methods` 非空时优先于兼容保留的单值 `method`
- 扫描时会将多个请求方法展开为独立映射，保持 `AutoMappingContractDataConverter` 兼容
- 默认 `consumes` 仍为 `application/json`；无请求体的 GET 不需要声明 `consumes = []`

## Contract 使用示例
```kotlin
@AutoMappingContract(paths = ["/user"])
interface UserContract {
    @AutoMappingContract(
        methods = [AutoMappingContract.Method.GET, AutoMappingContract.Method.POST],
        paths = ["/info"],
        beanType = UserService::class,
        beanMethod = "info",
    )
    fun info()
}
```

## 构建命令
```bash
# 构建子项目（避免根项目 Kotlin target 问题）
./gradlew :springmvc-automapping:build -x test
./gradlew :sample:build -x test

# 运行示例
./gradlew :sample:bootRun
```

## 已知限制
1. 多路径模式带路径变量时会抛异常（设计限制，防止缓存冲突）
2. 嵌套对象参数绑定不支持
3. 方法有多个原始类型参数时，非路径变量参数需通过 Query 传递

## 测试端点 (sample)
- GET `/user/profile/{name}?age=25` - 路径变量 + Query
- POST `/user/update/{name}` + JSON Body - 路径变量 + Body
- GET `/user/rename/{name}` - 路径变量注入对象
- POST `/user/rename2/{name}` + JSON Body - 路径变量注入 Body
