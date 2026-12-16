package com.lesofn.archforge.server.admin;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * sa-token keeps its DAO in a static, set by whichever application context started last. The test framework keeps
 * several contexts and pauses the ones not in use, so a test could run in one context while sa-token still talked to
 * the stopped Redis connection of another ("LettuceConnectionFactory has been STOPPED") — depending only on the
 * order of the test classes. Every (re)start of a context binds sa-token to that context's DAO.
 */
@Component
class SaTokenDaoRebinder implements SmartLifecycle {

    private final SaTokenDao saTokenDao;
    private volatile boolean running;

    SaTokenDaoRebinder(SaTokenDao saTokenDao) {
        this.saTokenDao = saTokenDao;
    }

    @Override
    public void start() {
        SaManager.setSaTokenDao(saTokenDao);
        running = true;
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() { return running; }
}
