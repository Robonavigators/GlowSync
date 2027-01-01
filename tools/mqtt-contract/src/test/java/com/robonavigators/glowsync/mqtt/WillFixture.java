package com.robonavigators.glowsync.mqtt;

import java.util.Map;
import java.util.concurrent.CountDownLatch;

/** Disposable child process; forced exit tests genuine MQTT Last Will delivery. */
public final class WillFixture {
    public static void main(String[] args) throws Exception {
        var session=new BrokerSession(new DiscoveryContract("willfixture2027"),Map::of,command->{});
        session.start("127.0.0.1",18883,false,null,null);
        new CountDownLatch(1).await();
    }
}
