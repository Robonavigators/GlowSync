package com.robonavigators.glowsync.mqtt;

import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.MqttGlobalPublishFilter;
import com.hivemq.client.mqtt.mqtt3.Mqtt3Client;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONObject;

/**
 * Optional, explicitly started broker session. No network activity in the constructor.
 * The future Android owner supplies actual state and handles consent requests on its UI thread.
 */
public final class BrokerSession implements AutoCloseable {
    private final DiscoveryContract topics;
    private final Supplier<Map<String,String>> state;
    private final Consumer<DiscoveryContract.Command> commands;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private final Map<String,DiscoveryContract.Command> pending=new ConcurrentHashMap<>();
    private final Map<String,String> lastState=new HashMap<>();
    private final AtomicBoolean stopped=new AtomicBoolean(false);
    private final AtomicBoolean discoveryRequested=new AtomicBoolean(true);
    private final AtomicBoolean stopRequested=new AtomicBoolean(false);
    private final AtomicBoolean startRequested=new AtomicBoolean(false);
    private final AtomicInteger generation=new AtomicInteger();
    private volatile Mqtt3AsyncClient client;
    private volatile boolean available;
    private byte[] connectionPassword;
    private int subscribedGeneration=-1;

    public BrokerSession(DiscoveryContract topics,Supplier<Map<String,String>> state,
                         Consumer<DiscoveryContract.Command> commands) {
        this.topics=topics; this.state=state; this.commands=commands;
    }
    private static byte[] bytes(String body) { return body.getBytes(StandardCharsets.UTF_8); }
    public boolean isAvailable() { return available; }

    /** Host/port are provided explicitly by the user. Default TLS validates certificates and hostnames. */
    public synchronized void start(String host,int port,boolean tls,String username,byte[] password) {
        if(client!=null || stopped.get()) throw new IllegalStateException("Already started or closed");
        if(host==null || !host.matches("[A-Za-z0-9.:-]{1,253}") || port<1 || port>65535)
            throw new IllegalArgumentException("Invalid broker address");
        if(password!=null && (username==null || username.trim().isEmpty())) throw new IllegalArgumentException("Username required");
        var builder=Mqtt3Client.builder().identifier(topics.clientId()).serverHost(host).serverPort(port)
            .automaticReconnectWithDefaultConfig()
            .addConnectedListener(context -> {
                generation.incrementAndGet(); discoveryRequested.set(true);
                if(stopped.get()) {
                    // A connection completing concurrently with close must not remain live.
                    var current=client;
                    if(current!=null) current.disconnect();
                }
            })
            .addDisconnectedListener(context -> {
                available=false;
                pending.clear(); startRequested.set(false);
                if(stopped.get()) context.getReconnector().reconnect(false);
            });
        if(tls) builder.sslWithDefaultConfig();
        client=builder.buildAsync();
        client.publishes(MqttGlobalPublishFilter.ALL,this::incoming);
        var connect=client.connectWith().cleanSession(true).keepAlive(30)
            .willPublish().topic(topics.availability()).qos(MqttQos.AT_LEAST_ONCE)
                .retain(true).payload(bytes("offline")).applyWillPublish();
        // Reconnect needs the credential bytes until this session is closed. Never log or
        // persist these in the transport; the Android owner will use a Keystore-backed store.
        connectionPassword=password==null?null:Arrays.copyOf(password,password.length);
        if(username!=null && !username.trim().isEmpty()) {
            var auth=connect.simpleAuth().username(username);
            if(connectionPassword!=null) auth.password(connectionPassword);
            auth.applySimpleAuth();
        }
        connect.send();
        worker.scheduleWithFixedDelay(this::tick,0,500,TimeUnit.MILLISECONDS);
    }

    private void incoming(Mqtt3Publish message) {
        if(stopped.get()) return;
        String topic=message.getTopic().toString();
        if(topic.equals(topics.birth())) {
            if(Arrays.equals(message.getPayloadAsBytes(),bytes("online"))) discoveryRequested.set(true);
            return;
        }
        if(!available) return;
        topics.parse(topic,message.getPayloadAsBytes(),message.isRetain()).ifPresent(command -> {
            if(command.entity().equals("sync")) {
                if(command.value().equals("STOP")) { stopRequested.set(true); startRequested.set(false); }
                else startRequested.set(true);
            } else pending.put(command.entity(),command); // at most one queued value per supported control
        });
    }

    private void send(String topic,String body,boolean retained) throws Exception {
        client.publishWith().topic(topic).qos(MqttQos.AT_LEAST_ONCE).retain(retained)
            .payload(bytes(body)).send().get(5,TimeUnit.SECONDS);
    }

    private void tick() {
        if(stopped.get() || client==null || !client.getState().isConnected()) return;
        try {
            int current=generation.get();
            if(subscribedGeneration!=current) {
                available=false;
                for(var entity:topics.entities()) if(entity.component().equals("switch") || entity.component().equals("number") || entity.component().equals("select"))
                    client.subscribeWith().topicFilter(topics.command(entity)).qos(MqttQos.AT_LEAST_ONCE).send().get(5,TimeUnit.SECONDS);
                client.subscribeWith().topicFilter(topics.birth()).qos(MqttQos.AT_LEAST_ONCE).send().get(5,TimeUnit.SECONDS);
                if(current!=generation.get() || stopped.get()) return;
                subscribedGeneration=current; lastState.clear(); discoveryRequested.set(true);
            }
            if(discoveryRequested.getAndSet(false)) {
                for(var entity:topics.entities()) send(topics.discovery(entity),new JSONObject(topics.config(entity)).toString(),true);
                lastState.clear();
            }
            if(stopRequested.getAndSet(false)) commands.accept(new DiscoveryContract.Command("sync","STOP"));
            if(startRequested.getAndSet(false)) commands.accept(new DiscoveryContract.Command("sync","REQUEST_CAPTURE_CONSENT"));
            for(var entry:pending.entrySet()) if(pending.remove(entry.getKey(),entry.getValue())) commands.accept(entry.getValue());
            // The provider returns actual local state, not requested state. No images or network identifiers.
            Map<String,String> snapshot=state.get();
            for(var entity:topics.entities()) {
                String value=snapshot.get(entity.id());
                if(value!=null && !value.equals(lastState.get(entity.id()))) {
                    send(topics.state(entity),value,true); lastState.put(entity.id(),value);
                }
            }
            if(!available && !stopped.get() && current==generation.get()) {
                send(topics.availability(),"online",true); available=true;
            }
        } catch(Exception ignored) {
            // Next tick retries setup; never log the broker address, auth, or messages.
            available=false; subscribedGeneration=-1; discoveryRequested.set(true);
        }
    }

    public boolean awaitClosed(long time,TimeUnit unit) {
        try { return worker.awaitTermination(time,unit); }
        catch(InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }

    /** Non-blocking caller; worker sends retained offline before a graceful disconnect. */
    @Override public synchronized void close() {
        if(!stopped.compareAndSet(false,true)) return;
        available=false; pending.clear(); startRequested.set(false); stopRequested.set(false);
        worker.execute(() -> {
            var current=client;
            if(current!=null) {
                try {
                    if(current.getState().isConnected()) send(topics.availability(),"offline",true);
                } catch(Exception ignored) { }
                try { current.disconnect().get(5,TimeUnit.SECONDS); } catch(Exception ignored) { }
            }
            if(connectionPassword!=null) { Arrays.fill(connectionPassword,(byte)0); connectionPassword=null; }
        });
        worker.shutdown();
    }
}
