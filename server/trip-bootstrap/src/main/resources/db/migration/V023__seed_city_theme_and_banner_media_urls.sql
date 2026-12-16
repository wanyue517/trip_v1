-- V023: Seed server-hosted media URLs into kb_city_profile, kb_trip_theme, home_banner, and kb_city_guide_entry
-- Strictly MySQL 8 & H2 compatible; only fills NULL or blank URLs so Admin-uploaded custom URLs are preserved.

-- 1. City Master cover_image_url (all city-scoped views inherit from kb_city_profile)
UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_xian.jpg'
WHERE city_name IN ('西安', '洛阳', '汉中', '开封') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_chengdu.jpg'
WHERE city_name IN ('成都', '乐山', '九寨沟', '眉山') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_chongqing.jpg'
WHERE city_name IN ('重庆', '长沙', '武汉', '贵阳') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_shanxi.jpg'
WHERE city_name IN ('太原', '平遥', '大同', '临汾', '运城', '忻州', '晋中') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_coast.jpg'
WHERE city_name IN ('青岛', '威海', '大连', '厦门', '泉州', '三亚', '烟台', '珠海', '秦皇岛') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_northeast.jpg'
WHERE city_name IN ('哈尔滨', '沈阳', '长春', '延吉', '漠河', '乌鲁木齐') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_yunnan.jpg'
WHERE city_name IN ('昆明', '大理', '丽江', '香格里拉', '桂林', '阳朔') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_nanjing.jpg'
WHERE city_name IN ('南京', '扬州', '镇江') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_suzhou.jpg'
WHERE city_name IN ('苏州', '无锡', '嘉兴') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_jiangnan.jpg'
WHERE city_name IN ('杭州', '绍兴', '宁波', '黄山') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_shanghai.jpg'
WHERE city_name IN ('上海', '广州', '深圳', '香港', '澳门') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_museum.jpg'
WHERE city_name IN ('北京', '天津', '济南', '淄博') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_city_profile SET cover_image_url = '/api/v1/media/static/photo_journey.jpg'
WHERE cover_image_url IS NULL OR cover_image_url = '';

-- 2. Backfill kb_trip_theme cover/illustration URLs
UPDATE kb_trip_theme SET cover_image_url = '/api/v1/media/static/photo_jiangnan.jpg', illustration_url = '/api/v1/media/static/photo_jiangnan.jpg'
WHERE (theme_name LIKE '%江南%' OR theme_name LIKE '%水乡%') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_trip_theme SET cover_image_url = '/api/v1/media/static/photo_chengdu.jpg', illustration_url = '/api/v1/media/static/photo_chengdu.jpg'
WHERE (theme_name LIKE '%巴蜀%' OR theme_name LIKE '%川渝%') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_trip_theme SET cover_image_url = '/api/v1/media/static/photo_shanxi.jpg', illustration_url = '/api/v1/media/static/photo_shanxi.jpg'
WHERE (theme_name LIKE '%晋%' OR theme_name LIKE '%山西%' OR theme_name LIKE '%古建%') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_trip_theme SET cover_image_url = '/api/v1/media/static/photo_coast.jpg', illustration_url = '/api/v1/media/static/photo_coast.jpg'
WHERE (theme_name LIKE '%海%' OR theme_name LIKE '%胶东%' OR theme_name LIKE '%闽南%') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_trip_theme SET cover_image_url = '/api/v1/media/static/photo_yunnan.jpg', illustration_url = '/api/v1/media/static/photo_yunnan.jpg'
WHERE (theme_name LIKE '%滇%' OR theme_name LIKE '%云南%' OR theme_name LIKE '%彩云%') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_trip_theme SET cover_image_url = '/api/v1/media/static/photo_northeast.jpg', illustration_url = '/api/v1/media/static/photo_northeast.jpg'
WHERE (theme_name LIKE '%雪%' OR theme_name LIKE '%东北%' OR theme_name LIKE '%北国%') AND (cover_image_url IS NULL OR cover_image_url = '');

UPDATE kb_trip_theme SET cover_image_url = '/api/v1/media/static/photo_journey.jpg', illustration_url = '/api/v1/media/static/photo_journey.jpg'
WHERE cover_image_url IS NULL OR cover_image_url = '';

-- 3. Backfill home_banner image_url
UPDATE app_home_banner SET image_url = '/api/v1/media/static/photo_chongqing.jpg'
WHERE (title LIKE '%重庆%' OR title LIKE '%巴蜀%' OR title LIKE '%山城%') AND (image_url IS NULL OR image_url = '');

UPDATE app_home_banner SET image_url = '/api/v1/media/static/photo_shanxi.jpg'
WHERE (title LIKE '%山西%' OR title LIKE '%平遥%' OR title LIKE '%大同%') AND (image_url IS NULL OR image_url = '');

UPDATE app_home_banner SET image_url = '/api/v1/media/static/photo_coast.jpg'
WHERE (title LIKE '%海%' OR title LIKE '%青岛%' OR title LIKE '%威海%' OR title LIKE '%三亚%') AND (image_url IS NULL OR image_url = '');

UPDATE app_home_banner SET image_url = '/api/v1/media/static/photo_jiangnan.jpg'
WHERE image_url IS NULL OR image_url = '';

-- 4. Backfill kb_city_guide_entry image_url (FOOD -> photo_food, CULTURE/museum -> photo_museum, else inherit parent city cover_image_url)
UPDATE kb_city_guide_entry SET image_url = '/api/v1/media/static/photo_food.jpg'
WHERE (poi_type = 'FOOD_LANDMARK' OR category = 'FOOD') AND (image_url IS NULL OR image_url = '');

UPDATE kb_city_guide_entry SET image_url = '/api/v1/media/static/photo_museum.jpg'
WHERE poi_type = 'CULTURE' AND (image_url IS NULL OR image_url = '');

UPDATE kb_city_guide_entry SET image_url = '/api/v1/media/static/photo_hotel.jpg'
WHERE category = 'HOTEL_ZONE' AND (image_url IS NULL OR image_url = '');

UPDATE kb_city_guide_entry e
SET image_url = (
    SELECT c.cover_image_url FROM kb_city_profile c
    WHERE c.city_name = e.city_name AND c.cover_image_url IS NOT NULL AND c.cover_image_url <> ''
    LIMIT 1
)
WHERE (e.image_url IS NULL OR e.image_url = '')
  AND EXISTS (
      SELECT 1 FROM kb_city_profile c
      WHERE c.city_name = e.city_name AND c.cover_image_url IS NOT NULL AND c.cover_image_url <> ''
  );
