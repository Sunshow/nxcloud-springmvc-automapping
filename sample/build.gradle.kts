dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation(project(":ext-spring-boot-starter-springmvc-automapping"))
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation(libs.nxcloud.core.base)
}