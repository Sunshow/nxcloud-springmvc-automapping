dependencies {
    api(project(":springmvc-automapping"))
    api("org.springframework.boot:spring-boot-autoconfigure")
    api("org.springframework.boot:spring-boot-http-converter")

    compileOnly("org.springframework:spring-webmvc")
    compileOnly("tools.jackson.core:jackson-databind")
}
