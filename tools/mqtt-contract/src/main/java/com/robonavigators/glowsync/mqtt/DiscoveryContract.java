package com.robonavigators.glowsync.mqtt;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Transport-independent discovery and command contract for eventual native integration. */
public final class DiscoveryContract {
    public static final class Entity {
        private final String component,id,name,unit,min,max,step;
        Entity(String component,String id,String name,String unit,String min,String max,String step) {
            this.component=component; this.id=id; this.name=name; this.unit=unit;
            this.min=min; this.max=max; this.step=step;
        }
        public String component() { return component; }
        public String id() { return id; }
    }
    public static final class Command {
        private final String entity,value;
        public Command(String entity,String value) { this.entity=entity; this.value=value; }
        public String entity() { return entity; }
        public String value() { return value; }
    }
    private final String device;
    public DiscoveryContract(String installationId) {
        if (installationId == null || !installationId.matches("[a-z0-9]{12,32}")) throw new IllegalArgumentException("Invalid installation ID");
        device = "glowsync_" + installationId;
    }
    public List<Entity> entities() {
        return Collections.unmodifiableList(Arrays.asList(
            new Entity("switch","sync","Ambient lighting",null,null,null,null),
            new Entity("number","brightness","Brightness","%","0","200","1"),
            new Entity("number","saturation","Saturation","%","0","200","1"),
            new Entity("number","gamma","Gamma",null,"0.5","2.5","0.1"),
            new Entity("number","red_balance","Red balance","%","0","200","1"),
            new Entity("number","green_balance","Green balance","%","0","200","1"),
            new Entity("number","blue_balance","Blue balance","%","0","200","1"),
            new Entity("number","smoothing","Transition smoothing","ms","0","1000","1"),
            new Entity("binary_sensor","capture","Screen capture",null,null,null,null),
            new Entity("sensor","capture_fps","Capture rate","fps",null,null,null),
            new Entity("binary_sensor","streaming","Streaming",null,null,null,null),
            new Entity("select","dark_mode","Dark screen response",null,null,null,null),
            new Entity("sensor","verified_controllers","HTTP-verified WLED controllers",null,null,null,null),
            new Entity("sensor","controller_http_ms","Last WLED HTTP check","ms",null,null,null)
        ));
    }
    public String clientId() { return device; }
    public String availability() { return device + "/availability"; }
    public String birth() { return "homeassistant/status"; }
    public String state(Entity e) { return device + "/" + e.id + "/state"; }
    public String command(Entity e) { return device + "/" + e.id + "/set"; }
    public String discovery(Entity e) { return "homeassistant/"+e.component+"/"+device+"/"+e.id+"/config"; }

    public Map<String,Object> config(Entity e) {
        Map<String,Object> config = new LinkedHashMap<>();
        config.put("name",e.name); config.put("unique_id",device+"_"+e.id);
        Map<String,Object> info=new LinkedHashMap<>();
        info.put("identifiers",Collections.singletonList(device)); info.put("name","GlowSync");
        info.put("manufacturer","Robonavigators"); info.put("model","Android TV");
        config.put("device",info);
        config.put("availability_topic",availability());
        config.put("payload_available","online"); config.put("payload_not_available","offline");
        config.put("state_topic",state(e)); config.put("qos",1);
        if(e.component.equals("switch") || e.component.equals("number") || e.component.equals("select")) {
            config.put("command_topic",command(e)); config.put("retain",false);
            config.put("optimistic",false);
        }
        if(e.component.equals("switch") || e.component.equals("binary_sensor")) {
            config.put("payload_on","ON"); config.put("payload_off","OFF");
        }
        if(e.component.equals("select")) config.put("options",Arrays.asList("Follow screen","Hold 2 seconds","Static warm"));
        if(e.unit!=null) config.put("unit_of_measurement",e.unit);
        if(e.component.equals("number")) {
            config.put("min",new BigDecimal(e.min)); config.put("max",new BigDecimal(e.max));
            config.put("step",new BigDecimal(e.step)); config.put("mode","slider");
        }
        return config;
    }

    /** Never apply retained commands after a reconnect, or accept arbitrary command topics. */
    public Optional<Command> parse(String topic,byte[] payload,boolean retained) {
        if(retained || payload==null || payload.length==0 || payload.length>32) return Optional.empty();
        String value = new String(payload,StandardCharsets.UTF_8).trim();
        for(Entity e:entities()) {
            if(!command(e).equals(topic)) continue;
            if(e.component.equals("switch")) {
                if(value.equals("ON")) return Optional.of(new Command(e.id,"REQUEST_CAPTURE_CONSENT"));
                if(value.equals("OFF")) return Optional.of(new Command(e.id,"STOP"));
                return Optional.empty();
            }
            if(e.component.equals("select")) {
                return Arrays.asList("Follow screen","Hold 2 seconds","Static warm").contains(value) ? Optional.of(new Command(e.id,value)) : Optional.empty();
            }
            if(!e.component.equals("number") || !value.matches("[0-9]{1,4}(\\.[0-9]{1,3})?")) return Optional.empty();
            BigDecimal n = new BigDecimal(value), min=new BigDecimal(e.min), max=new BigDecimal(e.max);
            if(n.compareTo(min)<0 || n.compareTo(max)>0 || n.subtract(min).remainder(new BigDecimal(e.step)).signum()!=0) return Optional.empty();
            return Optional.of(new Command(e.id,n.stripTrailingZeros().toPlainString()));
        }
        return Optional.empty();
    }
}
