package com.verifybypass.server.entity;

import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "licenses")
public class License {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "key_code", unique = true, nullable = false, length = 64)
    private String keyCode;

    @Column(name = "days", nullable = false)
    private Integer days;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @Column(name = "expire_time")
    private LocalDateTime expireTime;

    @Column(name = "status", length = 16)
    private String status; // ACTIVE, EXPIRED, DISABLED

    @Column(name = "bind_hwid", length = 128)
    private String bindHwid;

    @Column(name = "first_use_time")
    private LocalDateTime firstUseTime;

    @Column(name = "last_heartbeat")
    private LocalDateTime lastHeartbeat;

    @Column(name = "remark", length = 256)
    private String remark;

    @Column(name = "client_hash", length = 64)
    private String clientHash;

    @Column(name = "class_hashes", length = 512)
    private String classHashes;

    @PrePersist
    public void prePersist() {
        this.createTime = LocalDateTime.now();
        if (this.status == null) this.status = "ACTIVE";
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getKeyCode() { return keyCode; }
    public void setKeyCode(String keyCode) { this.keyCode = keyCode; }

    public Integer getDays() { return days; }
    public void setDays(Integer days) { this.days = days; }

    public LocalDateTime getCreateTime() { return createTime; }
    public void setCreateTime(LocalDateTime createTime) { this.createTime = createTime; }

    public LocalDateTime getExpireTime() { return expireTime; }
    public void setExpireTime(LocalDateTime expireTime) { this.expireTime = expireTime; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getBindHwid() { return bindHwid; }
    public void setBindHwid(String bindHwid) { this.bindHwid = bindHwid; }

    public LocalDateTime getFirstUseTime() { return firstUseTime; }
    public void setFirstUseTime(LocalDateTime firstUseTime) { this.firstUseTime = firstUseTime; }

    public LocalDateTime getLastHeartbeat() { return lastHeartbeat; }
    public void setLastHeartbeat(LocalDateTime lastHeartbeat) { this.lastHeartbeat = lastHeartbeat; }

    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }

    public String getClientHash() { return clientHash; }
    public void setClientHash(String clientHash) { this.clientHash = clientHash; }

    public String getClassHashes() { return classHashes; }
    public void setClassHashes(String classHashes) { this.classHashes = classHashes; }
}
