-- V042: Fix remaining anchor_name collisions discovered by full-table audit
-- 1. Zhangjiajie "黄龙洞与宝峰湖" was mis-tagged as anchor_name='黄龙', colliding with Aba's Huanglong (674097).
UPDATE kb_city_guide_entry
SET anchor_name = '黄龙洞'
WHERE id = 654215 AND anchor_name = '黄龙';

-- 2. Differentiate Changbaishan resort sub-entries from primary Changbaishan Tianchi scenic areas (624111 / 624096).
UPDATE kb_city_guide_entry
SET anchor_name = '长白山万达度假区'
WHERE id = 624097 AND anchor_name = '长白山';

UPDATE kb_city_guide_entry
SET anchor_name = '露水河狩猎度假区'
WHERE id = 624098 AND anchor_name = '长白山';
