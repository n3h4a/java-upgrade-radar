package com.n3h4a.radar.rules;

import java.util.List;

import com.n3h4a.radar.model.Finding;
import com.n3h4a.radar.scan.ConfigFile;

/** Spring Boot configuration keys that were renamed or removed on the way to 3.0. */
public final class ConfigChecks {

    /** {old key or prefix ("." at the end), replacement}. Prefixes keep the rest of the key. */
    static final String[][] REMOVED_IN_3_0 = {
        {"spring.redis.", "spring.data.redis."},
        {"spring.data.cassandra.", "spring.cassandra."},
        {"server.max-http-header-size", "server.max-http-request-header-size"},
        {"management.metrics.export.", "management.<product>.metrics.export."},
        {"management.trace.http.", "management.httpexchanges.recording."},
        {"management.endpoint.httptrace.", "management.endpoint.httpexchanges."},
        {"spring.jpa.hibernate.use-new-id-generator-mappings", "(removed: Hibernate 6 always uses the new generators)"},
        {"spring.sleuth.", "management.tracing."},
        {"spring.mvc.pathmatch.use-suffix-pattern", "(removed: suffix pattern matching is gone in Spring 6)"},
        {"spring.mvc.pathmatch.use-registered-suffix-pattern", "(removed: suffix pattern matching is gone in Spring 6)"},
        {"spring.mvc.contentnegotiation.favor-path-extension", "(removed in Spring 6)"},
        {"spring.data.elasticsearch.client.reactive.", "spring.elasticsearch."},
        {"spring.elasticsearch.rest.", "spring.elasticsearch."},
        {"spring.security.saml2.relyingparty.registration.*.identityprovider.", "...assertingparty."},
    };

    /** Deprecated during 2.x and removed in 3.0: fixable while still on 2.7. */
    static final String[][] DEPRECATED_IN_2X = {
        {"spring.resources.", "spring.web.resources."},
        {"spring.mvc.locale", "spring.web.locale"},
        {"spring.mvc.locale-resolver", "spring.web.locale-resolver"},
        {"spring.datasource.initialization-mode", "spring.sql.init.mode"},
        {"spring.datasource.schema", "spring.sql.init.schema-locations"},
        {"spring.datasource.data", "spring.sql.init.data-locations"},
        {"spring.datasource.platform", "spring.sql.init.platform"},
        {"spring.datasource.continue-on-error", "spring.sql.init.continue-on-error"},
        {"spring.datasource.separator", "spring.sql.init.separator"},
        {"spring.datasource.sql-script-encoding", "spring.sql.init.encoding"},
        {"spring.datasource.schema-username", "spring.sql.init.username"},
        {"spring.datasource.schema-password", "spring.sql.init.password"},
        {"spring.profiles", "spring.config.activate.on-profile"},
        {"logging.file", "logging.file.name"},
        {"logging.path", "logging.file.path"},
        {"logging.file.max-size", "logging.logback.rollingpolicy.max-file-size"},
        {"logging.file.max-history", "logging.logback.rollingpolicy.max-history"},
        {"logging.pattern.rolling-file-name", "logging.logback.rollingpolicy.file-name-pattern"},
        {"spring.http.encoding.", "server.servlet.encoding."},
        {"spring.http.converters.preferred-json-mapper", "spring.mvc.converters.preferred-json-mapper"},
        {"spring.http.log-request-details", "spring.mvc.log-request-details"},
        {"server.use-forward-headers", "server.forward-headers-strategy"},
        {"server.connection-timeout", "server.tomcat.connection-timeout (or jetty/netty/undertow)"},
        {"spring.batch.initialize-schema", "spring.batch.jdbc.initialize-schema"},
        {"spring.batch.schema", "spring.batch.jdbc.schema"},
        {"spring.batch.table-prefix", "spring.batch.jdbc.table-prefix"},
        {"management.server.servlet.context-path", "management.server.base-path"},
        {"management.health.status.order", "management.endpoint.health.status.order"},
        {"management.health.status.http-mapping", "management.endpoint.health.status.http-mapping"},
        {"spring.data.mongodb.grid-fs-database", "spring.data.mongodb.gridfs.database"},
        {"spring.flyway.check-location", "(removed)"},
        {"spring.liquibase.check-change-log-location", "(removed)"},
        {"server.servlet.path", "spring.mvc.servlet.path"},
        {"spring.mvc.favicon.enabled", "(removed)"},
        {"spring.config.use-legacy-processing", "(removed)"},
        {"spring.webflux.session.", "server.reactive.session."},
    };

    private ConfigChecks() {
    }

    public static void check(ConfigFile cfg, String module, List<Finding> out) {
        java.util.Set<String> parents = new java.util.HashSet<>();
        for (ConfigFile.Entry e : cfg.entries) {
            int dot = e.key.lastIndexOf('.');
            while (dot > 0) {
                parents.add(e.key.substring(0, dot));
                dot = e.key.lastIndexOf('.', dot - 1);
            }
        }
        for (ConfigFile.Entry e : cfg.entries) {
            if (parents.contains(e.key) && (e.value == null || e.value.isEmpty())) {
                continue; // a YAML mapping node such as "spring.profiles:" above "active: dev"
            }
            String hit = match(e.key, REMOVED_IN_3_0);
            if (hit != null) {
                out.add(new Finding(Catalog.BOOT_PROPERTIES_3, cfg.path, e.line, e.key, e.key + " -> " + hit, module));
                continue;
            }
            hit = match(e.key, DEPRECATED_IN_2X);
            if (hit != null) {
                out.add(new Finding(Catalog.BOOT_PROPERTIES_2X, cfg.path, e.line, e.key, e.key + " -> " + hit, module));
            }
        }
    }

    /** The replacement for a key, or null. Exact keys must match exactly (logging.file is not logging.file.name). */
    static String match(String key, String[][] table) {
        for (String[] row : table) {
            String old = row[0];
            if (old.contains("*")) {
                String head = old.substring(0, old.indexOf('*'));
                String tail = old.substring(old.indexOf('*') + 1);
                if (key.startsWith(head) && key.indexOf(tail, head.length()) > 0) {
                    return row[1];
                }
            } else if (old.endsWith(".")) {
                if (key.startsWith(old) && !(old.equals("spring.data.cassandra.")
                        && key.startsWith("spring.data.cassandra.repositories"))) {
                    return key.length() > old.length() && row[1].endsWith(".") ? row[1] + key.substring(old.length()) : row[1];
                }
            } else if (key.equals(old)) {
                return row[1];
            }
        }
        return null;
    }
}
