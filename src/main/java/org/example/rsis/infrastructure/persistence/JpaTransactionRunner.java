package org.example.rsis.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import org.example.rsis.application.port.persistence.TransactionRunner;

import java.util.function.Supplier;

/**
 * 작업 단위마다 {@link EntityManager}를 열고 닫는다. 같은 스레드의 중첩 호출은 바깥 작업 단위를 그대로 쓴다.
 * 저장소 구현체는 {@link #currentEntityManager()}로 현재 작업 단위의 EntityManager를 얻는다.
 */
public final class JpaTransactionRunner implements TransactionRunner {

    private final EntityManagerFactory emf;
    private final ThreadLocal<EntityManager> current = new ThreadLocal<>();

    public JpaTransactionRunner(EntityManagerFactory emf) {
        this.emf = emf;
    }

    @Override
    public <T> T readOnly(Supplier<T> work) {
        return run(work, false);
    }

    @Override
    public <T> T writeTx(Supplier<T> work) {
        return run(work, true);
    }

    /** 작업 단위 밖에서 호출하면 예외. */
    public EntityManager currentEntityManager() {
        EntityManager em = current.get();
        if (em == null) {
            throw new IllegalStateException("TransactionRunner 작업 단위 밖에서 저장소를 호출했습니다");
        }
        return em;
    }

    private <T> T run(Supplier<T> work, boolean write) {
        if (current.get() != null) {
            return work.get();
        }
        EntityManager em = emf.createEntityManager();
        current.set(em);
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            T result = work.get();
            if (write) {
                tx.commit();
            } else {
                tx.rollback();
            }
            return result;
        } catch (RuntimeException | Error e) {
            if (tx.isActive()) {
                tx.rollback();
            }
            throw e;
        } finally {
            current.remove();
            em.close();
        }
    }
}
