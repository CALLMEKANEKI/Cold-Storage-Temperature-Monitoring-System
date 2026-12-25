package com.coldstorage.client.api;

import com.coldstorage.client.model.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Dữ liệu giả theo JSON mẫu trong docs/API.md, tự phát sự kiện realtime bằng ScheduledExecutorService. */
public final class FakeDashboardApi implements DashboardApi {
    private final User user = new User(1, "admin", User.Role.ADMIN);
    private final List<Sensor> sensors = new ArrayList<>();
    private final List<Alert> alerts = new ArrayList<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private final Random random = new Random(42);
    private volatile boolean running;
    private long nextAlertId = 13;
    private Consumer<RealtimeEvents.ReadingNew> onReading = e -> {};
    private Consumer<RealtimeEvents.SensorStatus> onStatus = e -> {};
    private Consumer<Alert> onRaised = e -> {};
    private Consumer<Alert> onUpdated = e -> {};

    public FakeDashboardApi() {
        Instant now = Instant.now();
        sensors.add(new Sensor("S-001","Kho đông A - Cảm biến 1","Kho đông A, góc trái",Sensor.Status.ONLINE,true,now,
            new Reading(-18.4,62.5,false,now), new Threshold(-25,-15,2,0.5),0));
        sensors.add(new Sensor("S-002","Kho đông A - Cảm biến 2","Kho đông A, góc phải",Sensor.Status.ONLINE,true,now,
            new Reading(-19.1,60.0,false,now), new Threshold(-25,-15,2,0.5),0));
        sensors.add(new Sensor("S-003","Kho đông B - Cảm biến 1","Kho đông B, cửa ra vào",Sensor.Status.ONLINE,true,now,
            new Reading(-17.8,64.3,false,now), new Threshold(-25,-15,2,0.5),1));
        sensors.add(new Sensor("S-004","Kho mát - Cảm biến 1","Kho mát, giữa kho",Sensor.Status.OFFLINE,true,now.minusSeconds(1000),
            new Reading(4.1,70.2,false,now.minusSeconds(1000)), new Threshold(0,8,2,0.5),1));
        sensors.add(new Sensor("S-005","Kho mát - Cảm biến 2","Kho mát, gần cửa",Sensor.Status.ONLINE,true,now,
            new Reading(3.5,68.0,true,now), new Threshold(0,8,2,0.5),0));
        alerts.add(new Alert(12,"S-004",Alert.Type.SENSOR_OFFLINE,Alert.Severity.WARNING,Alert.Status.ACTIVE,
            "S-004: mất kết nối cảm biến",null,null,null,now.minusSeconds(900),null,null,null));
        alerts.add(new Alert(11,"S-003",Alert.Type.HIGH_TEMP,Alert.Severity.CRITICAL,Alert.Status.ACTIVE,
            "S-003: -12.5°C vượt ngưỡng tối đa -15.0°C",null,-12.5,-15.0,now.minusSeconds(600),null,null,null));
    }

    @Override public LoginResponse login(String u,String p){
        if(u==null||u.isBlank()||p==null||p.isBlank()) throw new IllegalArgumentException("Vui lòng nhập tài khoản và mật khẩu");
        User usr = "admin".equalsIgnoreCase(u.trim())? user : new User(2,u.trim(),User.Role.VIEWER);
        return new LoginResponse("fake-jwt-token", Instant.now().plusSeconds(8*3600), usr);
    }
    @Override public User me(){return user;}
    @Override public synchronized List<Sensor> sensors(){return List.copyOf(sensors);}
    @Override public synchronized Sensor sensor(String id){return sensors.stream().filter(s->s.id().equals(id)).findFirst()
        .orElseThrow(()->new NoSuchElementException("Không tìm thấy sensor "+id));}
    @Override public ReadingHistory readings(String sensorId,Instant from,Instant to,String interval){
        Sensor s=sensor(sensorId); String iv=interval==null?"raw":interval;
        long step = switch(iv){case "1m"->60;case "5m"->300;case "1h"->3600;default->10;};
        List<ReadingPoint> pts=new ArrayList<>(); double base=s.latestReading()!=null?s.latestReading().temperature():-18;
        Instant t=from==null?Instant.now().minusSeconds(3600):from; Instant end=to==null?Instant.now():to;
        Random r=new Random(sensorId.hashCode());
        while(!t.isAfter(end)&&pts.size()<2000){double v=Math.round((base+(r.nextDouble()-0.5))*10)/10.0;double h=Math.round((60+r.nextDouble()*10)*10)/10.0;
            pts.add(iv.equals("raw")?new ReadingPoint(t,v,v,v,h,1):new ReadingPoint(t,v,v-0.7,v+0.7,h, (int)step));
            t=t.plusSeconds(step);}
        return new ReadingHistory(sensorId,iv,from,to,pts);
    }
    @Override public synchronized ThresholdDetail threshold(String sensorId){Sensor s=sensor(sensorId);return new ThresholdDetail(s.id(),s.threshold().minTemp(),s.threshold().maxTemp(),s.threshold().breachCount(),s.threshold().hysteresis(),Instant.now());}
    @Override public synchronized ThresholdDetail updateThreshold(String sensorId,UpdateThresholdRequest req){req.validate();Sensor s=sensor(sensorId);Threshold th=new Threshold(req.minTemp(),req.maxTemp(),req.breachCount(),req.hysteresis());
        for(int i=0;i<sensors.size();i++) if(sensors.get(i).id().equals(sensorId)) sensors.set(i,sensors.get(i).withThreshold(th));
        return new ThresholdDetail(sensorId,th.minTemp(),th.maxTemp(),th.breachCount(),th.hysteresis(),Instant.now());}
    @Override public synchronized Page<Alert> alerts(String status,String type,String sensorId,Instant from,Instant to,int page,int size){
        java.util.Set<String> statuses = (status==null||status.isBlank()) ? java.util.Set.of()
            : java.util.Arrays.stream(status.split(",")).map(String::trim).map(s->s.toUpperCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toSet());
        List<Alert> f=alerts.stream().filter(a->statuses.isEmpty()||statuses.contains(a.status().name()))
            .filter(a->type==null||type.isBlank()||a.type().name().equals(type))
            .filter(a->sensorId==null||sensorId.isBlank()||a.sensorId().equals(sensorId)).toList();
        return new Page<>(f,page<=0?1:page,size<=0?50:size,f.size());}
    @Override public synchronized Alert acknowledge(long alertId){for(int i=0;i<alerts.size();i++){Alert a=alerts.get(i);if(a.id()==alertId){
        if(a.status()==Alert.Status.RESOLVED) throw new IllegalStateException("Cảnh báo đã RESOLVED");
        Alert u=a.acknowledged(Instant.now(),user.username());alerts.set(i,u);scheduler.execute(()->onUpdated.accept(u));return u;}}
        throw new NoSuchElementException("Không tìm thấy alert "+alertId);}
    @Override public synchronized DashboardSummary summary(){long on=sensors.stream().filter(s->s.status()==Sensor.Status.ONLINE).count();
        long act=alerts.stream().filter(a->a.status()!=Alert.Status.RESOLVED).count();
        long crit=alerts.stream().filter(a->a.status()!=Alert.Status.RESOLVED&&a.severity()==Alert.Severity.CRITICAL).count();
        return new DashboardSummary(sensors.size(),(int)on,(int)(sensors.size()-on),(int)act,(int)crit,Instant.now());}
    @Override public void setOnReadingNew(Consumer<RealtimeEvents.ReadingNew> h){onReading=h==null?e->{}:h;}
    @Override public void setOnSensorStatus(Consumer<RealtimeEvents.SensorStatus> h){onStatus=h==null?e->{}:h;}
    @Override public void setOnAlertRaised(Consumer<Alert> h){onRaised=h==null?e->{}:h;}
    @Override public void setOnAlertUpdated(Consumer<Alert> h){onUpdated=h==null?e->{}:h;}
    @Override public void startRealtime(){if(running)return;running=true;
        scheduler.scheduleAtFixedRate(this::tickReading,2,2,TimeUnit.SECONDS);
        scheduler.scheduleAtFixedRate(this::tickStatus,15,30,TimeUnit.SECONDS);}
    @Override public void stopRealtime(){running=false;}
    @Override public void close(){stopRealtime();scheduler.shutdownNow();}
    synchronized void tickReading(){if(!running)return;List<Sensor> online=sensors.stream().filter(s->s.status()==Sensor.Status.ONLINE&&s.latestReading()!=null).toList();if(online.isEmpty())return;
        Sensor s=online.get(random.nextInt(online.size()));double base=s.latestReading().temperature();
        double v=base+(random.nextDouble()-0.5)*0.6;Reading r=new Reading(Math.round(v*10)/10.0,Math.round((55+random.nextDouble()*20)*10)/10.0,random.nextDouble()<0.05,Instant.now());
        for(int i=0;i<sensors.size();i++) if(sensors.get(i).id().equals(s.id())) sensors.set(i,sensors.get(i).withLatestReading(r));
        RealtimeEvents.ReadingNew ev=new RealtimeEvents.ReadingNew(s.id(),r.temperature(),r.humidity(),r.doorOpen(),r.measuredAt());
        scheduler.execute(()->onReading.accept(ev));
        // Chỉ sinh cảnh báo khi THẬT sự vượt ngưỡng và chưa có cảnh báo ACTIVE cùng loại cho sensor đó (tránh spam như bản trước).
        Alert.Type type = r.temperature() > s.threshold().maxTemp() ? Alert.Type.HIGH_TEMP
                        : r.temperature() < s.threshold().minTemp() ? Alert.Type.LOW_TEMP : null;
        if(type!=null && alerts.stream().noneMatch(a->a.sensorId().equals(s.id())&&a.type()==type&&a.status()==Alert.Status.ACTIVE)){
            double ng = type==Alert.Type.HIGH_TEMP ? s.threshold().maxTemp() : s.threshold().minTemp();
            Alert.Severity sev = Math.abs(r.temperature()-ng) > 2 ? Alert.Severity.CRITICAL : Alert.Severity.WARNING;
            String msg = type==Alert.Type.HIGH_TEMP
                ? s.id()+": "+r.temperature()+"°C vượt ngưỡng tối đa "+ng+"°C"
                : s.id()+": "+r.temperature()+"°C dưới ngưỡng tối thiểu "+ng+"°C";
            Alert a=new Alert(nextAlertId++,s.id(),type,sev,Alert.Status.ACTIVE,msg,null,r.temperature(),ng,Instant.now(),null,null,null);
            alerts.add(0,a);scheduler.execute(()->onRaised.accept(a));}}
    synchronized void tickStatus(){if(!running)return;
        if(random.nextDouble() > 0.2) return; // chỉ thỉnh thoảng đổi trạng thái, tránh nhấp nháy liên tục
        Sensor s=sensors.get(random.nextInt(sensors.size()));
        Sensor.Status ns=s.status()==Sensor.Status.ONLINE?Sensor.Status.OFFLINE:Sensor.Status.ONLINE;
        for(int i=0;i<sensors.size();i++) if(sensors.get(i).id().equals(s.id())) sensors.set(i,sensors.get(i).withStatus(ns,Instant.now()));
        if(ns==Sensor.Status.OFFLINE && alerts.stream().noneMatch(a->a.sensorId().equals(s.id())&&a.type()==Alert.Type.SENSOR_OFFLINE&&a.status()==Alert.Status.ACTIVE)){
            Alert a=new Alert(nextAlertId++,s.id(),Alert.Type.SENSOR_OFFLINE,Alert.Severity.WARNING,Alert.Status.ACTIVE,
                s.id()+": mất kết nối cảm biến",null,null,null,Instant.now(),null,null,null);
            alerts.add(0,a);scheduler.execute(()->onRaised.accept(a));}
        if(ns==Sensor.Status.ONLINE){
            for(int i=0;i<alerts.size();i++){Alert a=alerts.get(i);
                if(a.sensorId().equals(s.id())&&a.type()==Alert.Type.SENSOR_OFFLINE&&a.status()!=Alert.Status.RESOLVED){
                    alerts.set(i,new Alert(a.id(),a.sensorId(),a.type(),a.severity(),Alert.Status.RESOLVED,a.message(),a.reason(),a.value(),a.threshold(),a.raisedAt(),a.acknowledgedAt(),a.acknowledgedBy(),Instant.now()));}}}
        scheduler.execute(()->onStatus.accept(new RealtimeEvents.SensorStatus(s.id(),ns,Instant.now())));}
}
