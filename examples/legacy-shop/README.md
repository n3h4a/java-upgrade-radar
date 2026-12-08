# legacy-shop (example)

A small, made-up Spring Boot 2.3 / Java 8 backend that uses the patterns real 2019-2021 codebases used:
`javax.*` everywhere, `WebSecurityConfigurerAdapter`, springfox, Sleuth and Hystrix, Hibernate 5 `@Type`
and Criteria, Spring Batch builder factories, JUnit 4 with the vintage engine excluded, a Nashorn script,
a Java 8 Docker image with CMS flags, and old property names.

It is not meant to build; it is input for `java-upgrade-radar`:

```bash
java -jar cli/target/java-upgrade-radar.jar examples/legacy-shop
```
