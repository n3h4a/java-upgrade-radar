package com.example.shop.orders.config;

import javax.annotation.PostConstruct;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;

import org.springframework.stereotype.Component;

/** Discount rules written in JavaScript by the pricing team and evaluated at runtime. */
@Component
public class PricingRules {

    private ScriptEngine engine;

    @PostConstruct
    void start() {
        engine = new ScriptEngineManager().getEngineByName("nashorn");
    }

    public Object discount(String rule, double total) throws Exception {
        engine.put("total", total);
        return engine.eval(rule);
    }
}
