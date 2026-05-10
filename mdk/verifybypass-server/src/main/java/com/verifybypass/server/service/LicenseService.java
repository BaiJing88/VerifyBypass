package com.verifybypass.server.service;

import com.verifybypass.server.entity.License;
import com.verifybypass.server.repository.LicenseRepository;
import com.verifybypass.server.util.AesUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

@Service
public class LicenseService {
    private final LicenseRepository repo;
    // Upper + lower + digits + symbols, excluding visually ambiguous chars: I, L, O, l, o, 0, 1
    private static final String CHARS = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789!@#$%^&*-_=+";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Value("${verifybypass.aes-key}")
    private String aesKey;

    public LicenseService(LicenseRepository repo) {
        this.repo = repo;
    }

    @PostConstruct
    public void init() {
        // Open-source: no hardcoded default admin key.
        // Use the admin panel or database seeding to create initial keys.
    }

    public List<License> generateBatch(int count, int days, String remark) {
        List<License> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            License lic = new License();
            lic.setKeyCode(generateKey());
            lic.setDays(days);
            lic.setRemark(remark);
            lic.setStatus("ACTIVE");
            list.add(lic);
        }
        return repo.saveAll(list);
    }

    private String generateKey() {
        StringBuilder sb = new StringBuilder("VB-");
        for (int i = 0; i < 25; i++) {
            sb.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        }
        return sb.toString();
    }

    public List<License> listAll() {
        return repo.findAll();
    }

    public Optional<License> findByKey(String keyCode) {
        return repo.findByKeyCode(keyCode);
    }

    public boolean delete(Long id) {
        if (repo.existsById(id)) {
            repo.deleteById(id);
            return true;
        }
        return false;
    }

    public boolean disable(Long id) {
        Optional<License> opt = repo.findById(id);
        if (opt.isPresent()) {
            License lic = opt.get();
            lic.setStatus("DISABLED");
            repo.save(lic);
            return true;
        }
        return false;
    }

    public boolean enable(Long id) {
        Optional<License> opt = repo.findById(id);
        if (opt.isPresent()) {
            License lic = opt.get();
            lic.setStatus("ACTIVE");
            repo.save(lic);
            return true;
        }
        return false;
    }

    public int batchDelete(List<Long> ids) {
        int count = 0;
        for (Long id : ids) {
            if (repo.existsById(id)) {
                repo.deleteById(id);
                count++;
            }
        }
        return count;
    }

    public int batchDisable(List<Long> ids) {
        int count = 0;
        for (Long id : ids) {
            Optional<License> opt = repo.findById(id);
            if (opt.isPresent()) {
                License lic = opt.get();
                lic.setStatus("DISABLED");
                repo.save(lic);
                count++;
            }
        }
        return count;
    }

    public int batchEnable(List<Long> ids) {
        int count = 0;
        for (Long id : ids) {
            Optional<License> opt = repo.findById(id);
            if (opt.isPresent()) {
                License lic = opt.get();
                lic.setStatus("ACTIVE");
                repo.save(lic);
                count++;
            }
        }
        return count;
    }
}
