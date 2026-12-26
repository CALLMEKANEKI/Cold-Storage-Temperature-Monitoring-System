package com.coldstorage.client.api;

import com.coldstorage.client.config.ServerAddress;
import com.coldstorage.client.model.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

/** Bản nối server thật (F5): REST bằng HttpClient + WebSocket ping 25s, reconnect backoff 1s..30s. */
public final class HttpDashboardApi implements DashboardApi {
    private final ServerAddress address; private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule()).configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,false);
    private String token; private volatile boolean running; private HttpClient wsClient; private java.net.http.WebSocket ws;
    private Consumer<RealtimeEvents.ReadingNew> onReading=e->{}; private Consumer<RealtimeEvents.SensorStatus> onStatus=e->{};
    private Consumer<Alert> onRaised=e->{}; private Consumer<Alert> onUpdated=e->{};
    public HttpDashboardApi(ServerAddress address){this.address=address;}
    private <T> T req(String method,String path,Object body,TypeReference<T> type){
        try{var b=HttpRequest.newBuilder(URI.create(address.apiBaseUrl()+path)).header("Accept","application/json");
            if(token!=null)b.header("Authorization","Bearer "+token);
            b.method(method, body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            if(body!=null)b.header("Content-Type","application/json");
            HttpResponse<String> r=http.send(b.build(),HttpResponse.BodyHandlers.ofString());
            if(r.statusCode()>=400) throw new IllegalStateException("HTTP "+r.statusCode()+": "+r.body());
            return type==null?null:mapper.readValue(r.body(),type);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new RuntimeException(e);}catch(Exception e){if(e instanceof RuntimeException re)throw re;throw new RuntimeException(e);}}
    @Override public LoginResponse login(String u,String p){var r=req("POST","/auth/login",java.util.Map.of("username",u,"password",p),new TypeReference<LoginResponse>(){});token=r.token();return r;}
    @Override public User me(){return req("GET","/auth/me",null,new TypeReference<User>(){});}
    @Override public List<Sensor> sensors(){var p=req("GET","/sensors",null,new TypeReference<Page<Sensor>>(){});return p.items();}
    @Override public Sensor sensor(String id){return req("GET","/sensors/"+id,null,new TypeReference<Sensor>(){});}
    @Override public ReadingHistory readings(String id,Instant f,Instant t,String iv){return req("GET","/sensors/"+id+"/readings?from="+f+"&to="+t+"&interval="+iv,null,new TypeReference<ReadingHistory>(){});}
    @Override public ThresholdDetail threshold(String id){return req("GET","/sensors/"+id+"/threshold",null,new TypeReference<ThresholdDetail>(){});}
    @Override public ThresholdDetail updateThreshold(String id,UpdateThresholdRequest r){r.validate();return req("PUT","/sensors/"+id+"/threshold",r,new TypeReference<ThresholdDetail>(){});}
    @Override public Page<Alert> alerts(String s,String ty,String sid,Instant f,Instant t,int page,int size){return req("GET","/alerts?page="+page+"&size="+size,null,new TypeReference<Page<Alert>>(){});}
    @Override public Alert acknowledge(long id){return req("POST","/alerts/"+id+"/ack",null,new TypeReference<Alert>(){});}
    @Override public DashboardSummary summary(){return req("GET","/dashboard/summary",null,new TypeReference<DashboardSummary>(){});}
    @Override public void setOnReadingNew(Consumer<RealtimeEvents.ReadingNew> h){onReading=h;}
    @Override public void setOnSensorStatus(Consumer<RealtimeEvents.SensorStatus> h){onStatus=h;}
    @Override public void setOnAlertRaised(Consumer<Alert> h){onRaised=h;}
    @Override public void setOnAlertUpdated(Consumer<Alert> h){onUpdated=h;}
    private final java.util.concurrent.ScheduledExecutorService scheduler = java.util.concurrent.Executors.newScheduledThreadPool(2);
    @Override public void startRealtime(){running=true;connect(1);}
    private void connect(long delay){
        if(!running)return;
        scheduler.schedule(() -> {
            if(!running) return;
            wsClient=HttpClient.newHttpClient();
            wsClient.newWebSocketBuilder().buildAsync(address.webSocketUri(token),new java.net.http.WebSocket.Listener(){
                StringBuilder buf=new StringBuilder();
                public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket w,CharSequence data,boolean last){buf.append(data);if(last){handle(buf.toString());buf.setLength(0);}return java.net.http.WebSocket.Listener.super.onText(w,data,last);}
                public void onError(java.net.http.WebSocket w,Throwable e){if(running)connect(Math.min(delay*2,30));}
                public java.util.concurrent.CompletionStage<?> onClose(java.net.http.WebSocket w,int c,String r){if(running)connect(Math.min(delay*2,30)); return java.net.http.WebSocket.Listener.super.onClose(w,c,r);}
            }).thenAccept(s->{ws=s; scheduler.scheduleAtFixedRate(()->{try{ws.sendText("{\"action\":\"ping\"}",true);}catch(Exception ignored){}},25,25,java.util.concurrent.TimeUnit.SECONDS); try{sensors();}catch(Exception ignored){}}).exceptionally(e->{if(running)connect(Math.min(delay*2,30));return null;});
        }, delay, java.util.concurrent.TimeUnit.SECONDS);
    }
    private void handle(String json){try{var n=mapper.readTree(json);String ev=n.path("event").asText();var data=n.path("data");
        switch(ev){case "reading.new"->onReading.accept(mapper.treeToValue(data,RealtimeEvents.ReadingNew.class));
            case "sensor.status"->onStatus.accept(mapper.treeToValue(data,RealtimeEvents.SensorStatus.class));
            case "alert.raised"->onRaised.accept(mapper.treeToValue(data,Alert.class));
            case "alert.updated"->onUpdated.accept(mapper.treeToValue(data,Alert.class));}}catch(Exception ignored){}}
    @Override public void stopRealtime(){running=false;if(ws!=null)ws.sendClose(1000,"bye");}
}
