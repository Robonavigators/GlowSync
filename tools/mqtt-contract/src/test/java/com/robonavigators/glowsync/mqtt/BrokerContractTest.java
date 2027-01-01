package com.robonavigators.glowsync.mqtt;

import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3Client;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class BrokerContractTest {
    private static final DiscoveryContract contract = new DiscoveryContract("fixture20270101");
    private static final byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }
    private static Mqtt3AsyncClient client() {
        return Mqtt3Client.builder().identifier(UUID.randomUUID().toString())
            .serverHost("127.0.0.1").serverPort(18883).buildAsync();
    }
    private static void send(Mqtt3AsyncClient client,String topic,String value,boolean retain) throws Exception {
        client.publishWith().topic(topic).qos(MqttQos.AT_LEAST_ONCE).retain(retain).payload(bytes(value)).send().get(5,TimeUnit.SECONDS);
    }
    private static LinkedBlockingQueue<Mqtt3Publish> listen(Mqtt3AsyncClient client,String topic) throws Exception {
        var queue=new LinkedBlockingQueue<Mqtt3Publish>();
        client.subscribeWith().topicFilter(topic).qos(MqttQos.AT_LEAST_ONCE).callback(queue::offer).send().get(5,TimeUnit.SECONDS);
        return queue;
    }
    private static Mqtt3Publish receive(LinkedBlockingQueue<Mqtt3Publish> queue) throws Exception {
        var message=queue.poll(5,TimeUnit.SECONDS); assertNotNull("Broker message missing",message); return message;
    }
    private static String body(Mqtt3Publish message) { return new String(message.getPayloadAsBytes(),StandardCharsets.UTF_8); }

    @Test public void commandValidationAndConsentBoundary() {
        var sync=contract.entities().get(0); var brightness=contract.entities().get(1);
        assertEquals("REQUEST_CAPTURE_CONSENT",contract.parse(contract.command(sync),bytes("ON"),false).orElseThrow().value());
        assertEquals("STOP",contract.parse(contract.command(sync),bytes("OFF"),false).orElseThrow().value());
        assertFalse(contract.parse(contract.command(sync),bytes("ON"),true).isPresent());
        for(String bad: new String[]{"NaN","Infinity","-1","201","1e2","foo","100000000000000000000000000000000000"}) {
            assertFalse(contract.parse(contract.command(brightness),bytes(bad),false).isPresent());
        }
        assertEquals("150",contract.parse(contract.command(brightness),bytes("150.0"),false).orElseThrow().value());
        assertFalse(contract.parse("another/device/set",bytes("100"),false).isPresent());
        assertFalse(contract.parse(contract.command(contract.entities().get(8)),bytes("ON"),false).isPresent());
    }

    @Test public void realBrokerDiscoveryCommandStateAndBirth() throws Exception {
        var glow=client(); var ha=client();
        var brightness=contract.entities().get(1);
        try {
            glow.connectWith().cleanSession(true).send().get(5,TimeUnit.SECONDS);
            ha.connectWith().cleanSession(true).send().get(5,TimeUnit.SECONDS);
            send(glow,contract.availability(),"online",true);
            send(glow,contract.discovery(brightness),new JSONObject(contract.config(brightness)).toString(),true);
            var discovery=listen(ha,contract.discovery(brightness));
            var cfg=receive(discovery); assertTrue(cfg.isRetain());
            var json=new JSONObject(body(cfg));
            assertEquals(contract.command(brightness),json.getString("command_topic"));
            assertEquals(contract.state(brightness),json.getString("state_topic"));
            assertFalse(json.getBoolean("optimistic")); assertFalse(json.getBoolean("retain"));

            var commands=listen(glow,contract.command(brightness));
            var states=listen(ha,contract.state(brightness));
            send(ha,contract.command(brightness),"125",false);
            var request=receive(commands);
            var accepted=contract.parse(request.getTopic().toString(),request.getPayloadAsBytes(),request.isRetain()).orElseThrow();
            send(glow,contract.state(brightness),accepted.value(),true);
            assertEquals("125",body(receive(states)));
            assertNull("State must not loop into commands",commands.poll(400,TimeUnit.MILLISECONDS));

            // New clean session sees retained state, not old transient commands.
            glow.disconnect().get(5,TimeUnit.SECONDS);
            glow=client(); glow.connectWith().cleanSession(true).send().get(5,TimeUnit.SECONDS);
            commands=listen(glow,contract.command(brightness));
            assertNull("Old command unexpectedly retained",commands.poll(400,TimeUnit.MILLISECONDS));
            var birth=listen(glow,contract.birth());
            send(ha,contract.birth(),"online",false);
            assertEquals("online",body(receive(birth)));
            send(glow,contract.discovery(brightness),new JSONObject(contract.config(brightness)).toString(),true);
            assertEquals(contract.command(brightness),new JSONObject(body(receive(discovery))).getString("command_topic"));
        } finally {
            if(glow.getState().isConnected()) { send(glow,contract.availability(),"offline",true); glow.disconnect().get(5,TimeUnit.SECONDS); }
            if(ha.getState().isConnected()) ha.disconnect().get(5,TimeUnit.SECONDS);
        }
    }
    @Test public void sessionPublishesActualStateAndStopsWithoutEcho() throws Exception {
        var ownTopics=new DiscoveryContract("session20270101");
        var brightness=ownTopics.entities().get(1);
        var sync=ownTopics.entities().get(0);
        var actual=new java.util.concurrent.ConcurrentHashMap<String,String>();
        actual.put("brightness","100"); actual.put("sync","OFF");
        var seen=new LinkedBlockingQueue<DiscoveryContract.Command>();
        var ha=client();
        try {
            ha.connectWith().cleanSession(true).send().get(5,TimeUnit.SECONDS);
            var availability=listen(ha,ownTopics.availability());
            var states=listen(ha,ownTopics.state(brightness));
            var syncState=listen(ha,ownTopics.state(sync));
            var discovery=listen(ha,ownTopics.discovery(brightness));
            try(var session=new BrokerSession(ownTopics,()->actual,command->{
                seen.offer(command);
                if(command.entity().equals("brightness")) actual.put(command.entity(),command.value());
            })) {
                assertFalse(session.isAvailable());
                session.start("127.0.0.1",18883,false,null,null);
                assertEquals("online",body(receive(availability)));
                for(int i=0;i<20 && !session.isAvailable();i++) Thread.sleep(50);
                assertTrue(session.isAvailable());
                assertEquals("100",body(receive(states)));
                assertEquals("OFF",body(receive(syncState)));
                assertEquals(ownTopics.state(brightness),new JSONObject(body(receive(discovery))).getString("state_topic"));
                send(ha,ownTopics.command(brightness),"130",false);
                assertEquals("130",seen.poll(5,TimeUnit.SECONDS).value());
                assertEquals("130",body(receive(states)));
                send(ha,ownTopics.command(sync),"ON",false);
                assertEquals("REQUEST_CAPTURE_CONSENT",seen.poll(5,TimeUnit.SECONDS).value());
                assertNull("Consent request must not masquerade as active state",syncState.poll(800,TimeUnit.MILLISECONDS));
                actual.put("brightness","90");
                assertEquals("90",body(receive(states)));
                assertNull("Local state must not echo into control commands",seen.poll(800,TimeUnit.MILLISECONDS));
                send(ha,ownTopics.birth(),"online",false);
                assertNotNull(receive(discovery));
            }
            assertEquals("offline",body(receive(availability)));
        } finally { if(ha.getState().isConnected()) ha.disconnect().get(5,TimeUnit.SECONDS); }
    }
    @Test public void authenticatedConnectionAndUntrustedTlsAreDistinguished() throws Exception {
        var authTopics=new DiscoveryContract("authfixture2027");
        try(var session=new BrokerSession(authTopics,Map::of,command->{})) {
            session.start("127.0.0.1",18884,false,"fixture",bytes("fixture-only-password"));
            for(int i=0;i<40 && !session.isAvailable();i++) Thread.sleep(250);
            assertTrue("Valid local test credentials could not connect",session.isAvailable());
        }
        var invalid=Mqtt3Client.builder().identifier(UUID.randomUUID().toString())
            .serverHost("127.0.0.1").serverPort(18884).buildAsync();
        try {
            invalid.connectWith().simpleAuth().username("fixture").password(bytes("incorrect")).applySimpleAuth().send().get(5,TimeUnit.SECONDS);
            fail("Incorrect password accepted");
        } catch(java.util.concurrent.ExecutionException expected) { assertFalse(invalid.getState().isConnected()); }

        var tls=Mqtt3Client.builder().identifier(UUID.randomUUID().toString())
            .serverHost("127.0.0.1").serverPort(18885).sslWithDefaultConfig().buildAsync();
        try { tls.connect().get(5,TimeUnit.SECONDS); fail("Untrusted certificate accepted"); }
        catch(java.util.concurrent.ExecutionException expected) { assertFalse(tls.getState().isConnected()); }
    }

    @Test public void willMarksApplicationOfflineAfterUnexpectedProcessExit() throws Exception {
        var topics=new DiscoveryContract("willfixture2027");
        var ha=client();
        Process child=null;
        try {
            ha.connect().get(5,TimeUnit.SECONDS);
            var availability=listen(ha,topics.availability());
            String java=System.getProperty("java.home")+"/bin/java";
            String classpath=System.getProperty("surefire.test.class.path",System.getProperty("java.class.path"));
            child=new ProcessBuilder(java,"-cp",classpath,"com.robonavigators.glowsync.mqtt.WillFixture")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            assertEquals("online",body(receive(availability)));
            child.destroyForcibly().waitFor(5,TimeUnit.SECONDS);
            assertEquals("offline",body(receive(availability)));
        } finally {
            if(child!=null && child.isAlive()) child.destroyForcibly();
            if(ha.getState().isConnected()) ha.disconnect().get(5,TimeUnit.SECONDS);
        }
    }
}
