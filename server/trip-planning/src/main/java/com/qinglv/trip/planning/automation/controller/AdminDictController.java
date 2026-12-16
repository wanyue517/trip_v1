package com.qinglv.trip.planning.automation.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.automation.entity.SysDictItem;
import com.qinglv.trip.planning.automation.mapper.SysDictItemMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Unified Dictionary API so Admin Console & Client UIs NEVER display raw uppercase backend enum constants.
 */
@RestController
@RequestMapping("/api/v1/admin/dicts")
@RequiredArgsConstructor
public class AdminDictController {

    private final SysDictItemMapper dictMapper;

    @GetMapping
    public R<Map<String, List<SysDictItem>>> listGrouped(@RequestParam(required = false) String dictType) {
        LambdaQueryWrapper<SysDictItem> q = new LambdaQueryWrapper<SysDictItem>()
                .eq(SysDictItem::getEnabled, true)
                .orderByAsc(SysDictItem::getDictType)
                .orderByAsc(SysDictItem::getSortOrder);
        if (dictType != null && !dictType.isBlank()) {
            q.eq(SysDictItem::getDictType, dictType.trim().toUpperCase());
        }
        List<SysDictItem> items = dictMapper.selectList(q);
        Map<String, List<SysDictItem>> grouped = new LinkedHashMap<>();
        for (SysDictItem item : items) {
            grouped.computeIfAbsent(item.getDictType(), k -> new ArrayList<>()).add(item);
        }
        return R.ok(grouped);
    }

    @PostMapping
    public R<SysDictItem> upsert(@RequestBody SysDictItem item) {
        Instant now = Instant.now();
        if (item.getId() == null) {
            item.setId(IdGenerator.nextId());
            if (item.getEnabled() == null) item.setEnabled(true);
            if (item.getSortOrder() == null) item.setSortOrder(10);
            item.setCreatedAt(now);
            item.setUpdatedAt(now);
            dictMapper.insert(item);
        } else {
            item.setUpdatedAt(now);
            dictMapper.updateById(item);
        }
        return R.ok(item);
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        dictMapper.deleteById(id);
        return R.ok(null);
    }
}
