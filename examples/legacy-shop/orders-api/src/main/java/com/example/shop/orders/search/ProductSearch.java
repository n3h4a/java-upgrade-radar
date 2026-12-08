package com.example.shop.orders.search;

import java.util.List;
import java.util.stream.Collectors;

import org.elasticsearch.index.query.QueryBuilders;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.query.NativeSearchQuery;
import org.springframework.data.elasticsearch.core.query.NativeSearchQueryBuilder;
import org.springframework.stereotype.Service;

@Service
public class ProductSearch {

    private final ElasticsearchRestTemplate template;

    public ProductSearch(ElasticsearchRestTemplate template) {
        this.template = template;
    }

    public List<String> names(String text) {
        NativeSearchQuery query = new NativeSearchQueryBuilder()
                .withQuery(QueryBuilders.matchQuery("name", text))
                .build();
        return template.search(query, Product.class).stream().map(SearchHit::getContent).map(Product::getName)
                .collect(Collectors.toList());
    }

    public static class Product {
        private String name;

        public String getName() {
            return name;
        }
    }
}
