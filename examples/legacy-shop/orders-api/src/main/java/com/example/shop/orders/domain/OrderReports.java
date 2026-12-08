package com.example.shop.orders.domain;

import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.hibernate.Session;
import org.hibernate.criterion.Restrictions;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class OrderReports {

    @PersistenceContext
    private EntityManager em;

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<Order> stuckOrders() {
        Session session = em.unwrap(Session.class);
        return session.createCriteria(Order.class)
                .add(Restrictions.eq("status", "PAYMENT_PENDING"))
                .list();
    }
}
