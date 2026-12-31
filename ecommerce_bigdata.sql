-- MySQL dump 10.13  Distrib 8.0.44, for Win64 (x86_64)
--
-- Host: 127.0.0.1    Database: ecommerce_bigdata
-- ------------------------------------------------------
-- Server version	8.0.44

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `auth_tokens`
--

DROP TABLE IF EXISTS `auth_tokens`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `auth_tokens` (
  `token_id` bigint NOT NULL AUTO_INCREMENT,
  `token` varchar(150) COLLATE utf8mb4_unicode_ci NOT NULL,
  `user_id` bigint NOT NULL,
  `expires_at` datetime NOT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`token_id`),
  UNIQUE KEY `token` (`token`),
  KEY `fk_auth_token_user` (`user_id`),
  CONSTRAINT `fk_auth_token_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `auth_tokens`
--

LOCK TABLES `auth_tokens` WRITE;
/*!40000 ALTER TABLE `auth_tokens` DISABLE KEYS */;
/*!40000 ALTER TABLE `auth_tokens` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `bigdata_event_summary`
--

DROP TABLE IF EXISTS `bigdata_event_summary`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bigdata_event_summary` (
  `event_type` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `event_count` bigint NOT NULL DEFAULT '0',
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`event_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `bigdata_event_summary`
--

LOCK TABLES `bigdata_event_summary` WRITE;
/*!40000 ALTER TABLE `bigdata_event_summary` DISABLE KEYS */;
INSERT INTO `bigdata_event_summary` VALUES ('ADD_TO_CART',926516,'2026-10-08 10:12:44'),('PURCHASE',742849,'2026-10-08 10:12:44'),('VIEW',40779399,'2026-10-08 10:12:44');
/*!40000 ALTER TABLE `bigdata_event_summary` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `bigdata_funnel`
--

DROP TABLE IF EXISTS `bigdata_funnel`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bigdata_funnel` (
  `id` int NOT NULL,
  `views` bigint NOT NULL DEFAULT '0',
  `carts` bigint NOT NULL DEFAULT '0',
  `purchases` bigint NOT NULL DEFAULT '0',
  `view_to_cart_rate` double DEFAULT '0',
  `cart_to_purchase_rate` double DEFAULT '0',
  `view_to_purchase_rate` double DEFAULT '0',
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `bigdata_funnel`
--

LOCK TABLES `bigdata_funnel` WRITE;
/*!40000 ALTER TABLE `bigdata_funnel` DISABLE KEYS */;
INSERT INTO `bigdata_funnel` VALUES (1,40779399,926516,742849,2.27,80.18,1.82,'2026-10-08 10:12:44');
/*!40000 ALTER TABLE `bigdata_funnel` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `bigdata_overview`
--

DROP TABLE IF EXISTS `bigdata_overview`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bigdata_overview` (
  `id` int NOT NULL,
  `total_events` bigint NOT NULL DEFAULT '0',
  `unique_users` bigint NOT NULL DEFAULT '0',
  `unique_products` bigint NOT NULL DEFAULT '0',
  `unique_categories` bigint NOT NULL DEFAULT '0',
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `bigdata_overview`
--

LOCK TABLES `bigdata_overview` WRITE;
/*!40000 ALTER TABLE `bigdata_overview` DISABLE KEYS */;
INSERT INTO `bigdata_overview` VALUES (1,42448764,3308390,164402,622,'2026-10-08 10:12:43');
/*!40000 ALTER TABLE `bigdata_overview` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `bigdata_top_brands`
--

DROP TABLE IF EXISTS `bigdata_top_brands`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bigdata_top_brands` (
  `brand` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `views` bigint NOT NULL DEFAULT '0',
  `carts` bigint NOT NULL DEFAULT '0',
  `purchases` bigint NOT NULL DEFAULT '0',
  `purchase_revenue` double DEFAULT '0',
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`brand`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `bigdata_top_brands`
--

LOCK TABLES `bigdata_top_brands` WRITE;
/*!40000 ALTER TABLE `bigdata_top_brands` DISABLE KEYS */;
INSERT INTO `bigdata_top_brands` VALUES ('acer',411871,9400,6882,3576719.519999996,'2026-10-08 10:12:44'),('apple',3770597,209084,142873,111209268.81999975,'2026-10-08 10:12:44'),('artel',325650,6429,6124,1034152.4099999992,'2026-10-08 10:12:44'),('bosch',544230,7155,5705,1248729.0900000003,'2026-10-08 10:12:44'),('cordiant',351996,5730,10551,517641.2100000004,'2026-10-08 10:12:44'),('elenberg',233515,8598,6190,259770.9999999995,'2026-10-08 10:12:44'),('huawei',1045572,42132,23501,4883421.739999991,'2026-10-08 10:12:44'),('indesit',278172,6905,5024,1250060.9499999995,'2026-10-08 10:12:44'),('lenovo',330608,2917,4578,1752638.5300000014,'2026-10-08 10:12:44'),('lg',540131,13546,8727,3387887.9599999944,'2026-10-08 10:12:44'),('lucente',644283,0,11578,3124113.370000002,'2026-10-08 10:12:44'),('nokian',175310,4906,4907,372997.63999999984,'2026-10-08 10:12:44'),('oppo',451449,20547,10891,2412959.7600000007,'2026-10-08 10:12:44'),('philips',271734,6502,4463,514433.39999999973,'2026-10-08 10:12:44'),('redmond',269944,5787,4003,273168.98,'2026-10-08 10:12:44'),('samsung',4806630,303249,172896,46407532.60999979,'2026-10-08 10:12:44'),('sony',439855,10060,6729,2478196.6799999997,'2026-10-08 10:12:44'),('triangle',206560,557,5835,288550.3799999999,'2026-10-08 10:12:44'),('vitek',228474,4581,4107,167098.65,'2026-10-08 10:12:44'),('xiaomi',2922650,104497,56616,9194033.289999982,'2026-10-08 10:12:44');
/*!40000 ALTER TABLE `bigdata_top_brands` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `bigdata_top_categories`
--

DROP TABLE IF EXISTS `bigdata_top_categories`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bigdata_top_categories` (
  `category` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `views` bigint NOT NULL DEFAULT '0',
  `carts` bigint NOT NULL DEFAULT '0',
  `purchases` bigint NOT NULL DEFAULT '0',
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `bigdata_top_categories`
--

LOCK TABLES `bigdata_top_categories` WRITE;
/*!40000 ALTER TABLE `bigdata_top_categories` DISABLE KEYS */;
INSERT INTO `bigdata_top_categories` VALUES ('2053013553375346967',292964,19951,8610,'2026-10-08 10:12:44'),('2053013553559896355',1823852,20873,44019,'2026-10-08 10:12:44'),('2053013553853497655',344182,1548,6384,'2026-10-08 10:12:44'),('2053013556168753601',686897,921,6735,'2026-10-08 10:12:44'),('2053013563173241677',346072,9951,7598,'2026-10-08 10:12:44'),('2053013563584283495',254870,0,5689,'2026-10-08 10:12:44'),('2053013563651392361',776646,0,10545,'2026-10-08 10:12:44'),('2053013563693335403',484594,0,6603,'2026-10-08 10:12:44'),('2053013563970159485',447889,5280,4740,'2026-10-08 10:12:44'),('apparel.shoes',759646,0,4255,'2026-10-08 10:12:44'),('appliances.environment.vacuum',772029,17263,12378,'2026-10-08 10:12:44'),('appliances.kitchen.refrigerators',863411,13126,11218,'2026-10-08 10:12:44'),('appliances.kitchen.washer',831279,21977,16148,'2026-10-08 10:12:44'),('auto.accessories.player',464272,1289,4647,'2026-10-08 10:12:44'),('computers.notebook',1106406,15627,15590,'2026-10-08 10:12:44'),('electronics.audio.headphone',1018542,51143,30503,'2026-10-08 10:12:44'),('electronics.clocks',1272783,20344,17906,'2026-10-08 10:12:44'),('electronics.smartphone',10619448,549765,338018,'2026-10-08 10:12:44'),('electronics.tablet',301992,9140,5603,'2026-10-08 10:12:44'),('electronics.video.tv',1055961,36224,21565,'2026-10-08 10:12:44');
/*!40000 ALTER TABLE `bigdata_top_categories` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `order_details`
--

DROP TABLE IF EXISTS `order_details`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `order_details` (
  `order_detail_id` bigint NOT NULL AUTO_INCREMENT,
  `order_id` bigint NOT NULL,
  `product_id` bigint NOT NULL,
  `quantity` int NOT NULL,
  `unit_price` decimal(38,2) NOT NULL,
  `subtotal` decimal(38,2) NOT NULL,
  PRIMARY KEY (`order_detail_id`),
  KEY `fk_order_detail_order` (`order_id`),
  KEY `fk_order_detail_product` (`product_id`),
  CONSTRAINT `fk_order_detail_order` FOREIGN KEY (`order_id`) REFERENCES `orders` (`order_id`),
  CONSTRAINT `fk_order_detail_product` FOREIGN KEY (`product_id`) REFERENCES `products` (`product_id`)
) ENGINE=InnoDB AUTO_INCREMENT=31 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `order_details`
--

LOCK TABLES `order_details` WRITE;
/*!40000 ALTER TABLE `order_details` DISABLE KEYS */;
INSERT INTO `order_details` VALUES (1,1,3,1,15990000.00,15990000.00),(2,1,4,1,12990000.00,12990000.00),(3,1,1,1,8990000.00,8990000.00),(4,2,1,1,8990000.00,8990000.00),(5,3,1,1,8990000.00,8990000.00),(6,4,2,1,18990000.00,18990000.00),(7,5,1,1,8990000.00,8990000.00),(8,6,4,1,12990000.00,12990000.00),(9,7,2,1,18990000.00,18990000.00),(10,8,4,1,12990000.00,12990000.00),(11,9,6,1,11990000.00,11990000.00),(12,10,2,1,18990000.00,18990000.00),(13,11,1,1,8990000.00,8990000.00),(14,11,3,1,15990000.00,15990000.00),(15,12,3,1,15990000.00,15990000.00),(16,13,3,1,15990000.00,15990000.00),(17,14,6,1,11990000.00,11990000.00),(18,15,4,1,12990000.00,12990000.00),(19,16,5,1,9490000.00,9490000.00),(20,17,6,1,11990000.00,11990000.00),(21,18,5,2,9490000.00,18980000.00),(22,19,1,1,8990000.00,8990000.00),(23,20,1,1,8990000.00,8990000.00),(24,21,9,1,9490000.00,9490000.00),(25,22,2,1,18990000.00,18990000.00),(26,23,4,1,12990000.00,12990000.00),(27,24,12,1,20990000.00,20990000.00),(28,25,12,1,20990000.00,20990000.00),(29,26,12,1,20990000.00,20990000.00),(30,27,11,1,13990000.00,13990000.00);
/*!40000 ALTER TABLE `order_details` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `orders`
--

DROP TABLE IF EXISTS `orders`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `orders` (
  `order_id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `customer_name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `phone` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `shipping_address` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `total_amount` decimal(38,2) NOT NULL,
  `order_status` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`order_id`),
  KEY `fk_order_user` (`user_id`),
  CONSTRAINT `fk_order_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=28 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `orders`
--

LOCK TABLES `orders` WRITE;
/*!40000 ALTER TABLE `orders` DISABLE KEYS */;
INSERT INTO `orders` VALUES (1,2,'Khách hàng mẫu','0900000001','Hà Nội',37970000.00,'PENDING','2026-07-29 15:20:49'),(2,2,'Khách hàng mẫu','0900000001','Hà Nội',8990000.00,'PENDING','2026-09-30 18:55:59'),(3,2,'Khách hàng mẫu','0900000001','Hà Nội',8990000.00,'PENDING','2026-10-02 15:39:57'),(4,2,'Khách hàng mẫu','0900000001','Hà Nội',18990000.00,'PENDING','2026-10-05 09:01:53'),(5,2,'Khách hàng mẫu','0900000001','Hà Nội',8990000.00,'PENDING','2026-10-05 09:59:07'),(6,2,'Khách hàng mẫu','0900000001','Hà Nội',12990000.00,'PENDING','2026-10-05 15:24:34'),(7,2,'Khách hàng mẫu','0900000001','Hà Nội',18990000.00,'PENDING','2026-10-05 15:29:33'),(8,2,'Khách hàng mẫu','0900000001','Hà Nội',12990000.00,'PENDING','2026-10-05 15:33:14'),(9,2,'Khách hàng mẫu','0900000001','Hà Nội',11990000.00,'PENDING','2026-10-05 16:41:01'),(10,2,'Khách hàng mẫu','0900000001','Hà Nội',18990000.00,'PENDING','2026-10-05 16:45:29'),(11,2,'Khách hàng mẫu','0900000001','Hà Nội',24980000.00,'PENDING','2026-10-08 10:29:39'),(12,2,'Khách hàng mẫu','0900000001','Hà Nội',15990000.00,'PENDING','2026-10-08 10:36:18'),(13,2,'Khách hàng mẫu','0900000001','Hà Nội',15990000.00,'PENDING','2026-10-08 10:50:42'),(14,2,'Khách hàng mẫu','0900000001','Hà Nội',11990000.00,'PENDING','2026-10-08 11:22:28'),(15,2,'Khách hàng mẫu','0900000001','Hà Nội',12990000.00,'PENDING','2026-10-08 11:26:39'),(16,2,'Khách hàng mẫu','0900000001','Hà Nội',9490000.00,'PENDING','2026-10-09 08:19:06'),(17,2,'Khách hàng mẫu','0900000001','Hà Nội',11990000.00,'PENDING','2026-10-10 13:30:33'),(18,2,'Khách hàng mẫu','0900000001','Hà Nội',18980000.00,'PENDING','2026-10-10 13:41:06'),(19,2,'Khách hàng mẫu','0900000001','Hà Nội',8990000.00,'PENDING','2026-10-11 14:23:46'),(20,2,'Khách hàng mẫu','0900000001','Hà Nội',8990000.00,'PENDING','2026-10-11 14:43:55'),(21,2,'Khách hàng mẫu','0900000001','Hà Nội',9490000.00,'PENDING','2026-10-11 14:45:38'),(22,2,'Khách hàng mẫu','0900000001','Hà Nội',18990000.00,'PENDING','2026-10-11 14:46:17'),(23,2,'Khách hàng mẫu','0900000001','Hà Nội',12990000.00,'PENDING','2026-10-12 10:10:10'),(24,2,'Khách hàng mẫu','0900000001','Hà Nội',20990000.00,'PENDING','2026-10-12 19:42:17'),(25,2,'Khách hàng mẫu','0900000001','Hà Nội',20990000.00,'PENDING','2026-10-12 19:43:08'),(26,2,'Khách hàng mẫu','0900000001','Hà Nội',20990000.00,'PENDING','2026-10-12 19:44:16'),(27,2,'Khách hàng mẫu','0900000001','Hà Nội',13990000.00,'PENDING','2026-10-12 19:47:30');
/*!40000 ALTER TABLE `orders` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `product_statistics`
--

DROP TABLE IF EXISTS `product_statistics`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `product_statistics` (
  `product_id` bigint NOT NULL,
  `view_count` bigint DEFAULT '0',
  `cart_count` bigint DEFAULT '0',
  `purchase_count` bigint DEFAULT '0',
  `purchase_quantity` bigint DEFAULT '0',
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `product_statistics`
--

LOCK TABLES `product_statistics` WRITE;
/*!40000 ALTER TABLE `product_statistics` DISABLE KEYS */;
INSERT INTO `product_statistics` VALUES (1,11,2,2,2,'2026-10-12 20:14:11'),(2,15,3,1,1,'2026-10-12 20:14:11'),(3,3,0,0,0,'2026-10-12 20:14:11'),(4,7,2,2,2,'2026-10-12 20:14:11'),(5,6,2,1,2,'2026-10-12 20:14:11'),(6,10,2,2,2,'2026-10-12 20:14:11'),(7,1,0,0,0,'2026-10-12 20:14:11'),(9,1,1,1,1,'2026-10-12 20:14:11'),(10,1,0,0,0,'2026-10-12 20:14:11'),(11,2,1,1,1,'2026-10-12 20:14:11'),(12,5,3,3,3,'2026-10-12 20:14:11'),(15,1,0,0,0,'2026-10-12 20:14:11'),(19,1,0,0,0,'2026-10-12 20:14:11'),(20,1,0,0,0,'2026-10-12 20:14:11');
/*!40000 ALTER TABLE `product_statistics` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `products`
--

DROP TABLE IF EXISTS `products`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `products` (
  `product_id` bigint NOT NULL AUTO_INCREMENT,
  `brand` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `category_id` bigint DEFAULT NULL,
  `description` text COLLATE utf8mb4_unicode_ci,
  `image_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `price` decimal(38,2) NOT NULL,
  `product_name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `stock_quantity` int DEFAULT NULL,
  `active` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`product_id`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `products`
--

LOCK TABLES `products` WRITE;
/*!40000 ALTER TABLE `products` DISABLE KEYS */;
INSERT INTO `products` VALUES (1,'Samsung',1,'Điện thoại Samsung màn hình đẹp, pin dung lượng cao.','/images/products/samsung-galaxy-a55.jpg',8990000.00,'Samsung Galaxy A55',13,1),(2,'Apple',1,'Điện thoại Apple hiệu năng cao và thiết kế hiện đại.','/images/products/iphone-15.jpg',18990000.00,'iPhone 15',11,1),(3,'ASUS',2,'Laptop phù hợp cho học tập và công việc văn phòng.','/images/products/asus-vivobook-15.jpg',15990000.00,'Laptop ASUS Vivobook 15',6,1),(4,'LG',3,'Smart Tivi độ phân giải 4K với màn hình 55 inch.','/images/products/lg-uhd.jpg',12990000.00,'Smart Tivi LG 55 inch',3,1),(5,'Samsung',4,'Máy giặt tiết kiệm điện với công nghệ Inverter.','/images/products/samsung-inverter.jpg',9490000.00,'Máy giặt Samsung Inverter',9,1),(6,'Panasonic',5,'Tủ lạnh dung tích lớn, phù hợp với gia đình.','/images/products/panasonic-nr.jpg',11990000.00,'Tủ lạnh Panasonic 326 lít',4,1),(7,'Samsung',1,'Điện thoại Samsung Galaxy S24, màn hình AMOLED, hiệu năng cao.','/images/products/samsung-galaxy-s24.jpg',18990000.00,'Samsung Galaxy S24',20,1),(8,'Xiaomi',1,'Điện thoại Xiaomi Redmi Note 13, màn hình AMOLED, pin dung lượng lớn.','/images/products/xiaomi-redmi-note-13.jpg',5990000.00,'Xiaomi Redmi Note 13',25,1),(9,'OPPO',1,'Điện thoại OPPO Reno 12, thiết kế mỏng nhẹ và camera chất lượng cao.','/images/products/oppo-reno-12.jpg',9490000.00,'OPPO Reno 12',17,1),(10,'Samsung',1,'Điện thoại Samsung Galaxy A35, màn hình Super AMOLED và pin 5000mAh.','/images/products/samsung-galaxy-a35.jpg',7990000.00,'Samsung Galaxy A35',30,1),(11,'ASUS',2,'Laptop ASUS Vivobook 14 thiết kế gọn nhẹ, phù hợp học tập và làm việc.','/images/products/asus-vivobook-14.jpg',13990000.00,'ASUS Vivobook 14',14,1),(12,'ASUS',2,'Laptop ASUS TUF Gaming A15 có hiệu năng mạnh, phù hợp chơi game và công việc nặng.','/images/products/asus-tuf-a15.jpg',20990000.00,'ASUS TUF Gaming A15',9,1),(13,'Acer',2,'Laptop Acer Aspire 5 phù hợp học tập, văn phòng và giải trí.','/images/products/acer-aspire-5.jpg',13490000.00,'Acer Aspire 5',18,1),(14,'LG',3,'Smart Tivi LG OLED 55 inch có chất lượng hình ảnh cao và màu sắc sống động.','/images/products/lg-oled-55.jpg',19990000.00,'LG OLED 55 inch',10,1),(15,'LG',3,'Smart Tivi LG QNED 55 inch hỗ trợ hình ảnh sắc nét và nhiều tính năng thông minh.','/images/products/lg-qned-55.jpg',15990000.00,'LG QNED 55 inch',12,1),(16,'Samsung',3,'Smart Tivi Samsung Crystal UHD 55 inch có độ phân giải 4K và thiết kế hiện đại.','/images/products/samsung-tv-55.jpg',13990000.00,'Samsung Crystal UHD 55 inch',14,1),(17,'Samsung',4,'Máy giặt Samsung Inverter 9kg tiết kiệm điện và phù hợp gia đình nhỏ.','/images/products/samsung-washing-9kg.jpg',8490000.00,'Máy giặt Samsung Inverter 9kg',15,1),(18,'Samsung',4,'Máy giặt Samsung Inverter 12kg có khối lượng giặt lớn và nhiều chế độ tiện lợi.','/images/products/samsung-washing-12kg.jpg',10990000.00,'Máy giặt Samsung Inverter 12kg',12,1),(19,'LG',4,'Máy giặt LG Inverter 10kg vận hành êm và hỗ trợ nhiều chương trình giặt.','/images/products/lg-washing-10kg.jpg',9490000.00,'Máy giặt LG Inverter 10kg',13,1),(20,'Panasonic',5,'Tủ lạnh Panasonic 360 lít sử dụng công nghệ Inverter và tiết kiệm điện.','/images/products/panasonic-fridge-360l.jpg',12990000.00,'Tủ lạnh Panasonic 360 lít',12,1),(21,'Panasonic',5,'Tủ lạnh Panasonic 341 lít phù hợp gia đình nhỏ và có khả năng làm lạnh hiệu quả.','/images/products/panasonic-fridge-341l.jpg',11490000.00,'Tủ lạnh Panasonic 341 lít',15,1),(22,'Samsung',5,'Tủ lạnh Samsung 305 lít có công nghệ Inverter và thiết kế hiện đại.','/images/products/samsung-fridge-305l.jpg',10990000.00,'Tủ lạnh Samsung 305 lít',13,1);
/*!40000 ALTER TABLE `products` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `users`
--

DROP TABLE IF EXISTS `users`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `users` (
  `user_id` bigint NOT NULL AUTO_INCREMENT,
  `full_name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `email` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `password_hash` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `role` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'CUSTOMER',
  `active` tinyint(1) NOT NULL DEFAULT '1',
  `phone` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `address` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`),
  UNIQUE KEY `email` (`email`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `users`
--

LOCK TABLES `users` WRITE;
/*!40000 ALTER TABLE `users` DISABLE KEYS */;
INSERT INTO `users` VALUES (1,'Quản trị viên','admin@example.test','$2a$10$Ge4N7vXW.peF3HsXnSX2LuNSBtQrliVg9OCDp3EaBJ72W64CBM4A2','ADMIN',1,'0900000000','Hà Nội','2026-07-29 15:00:00'),(2,'Khách hàng mẫu','customer@example.test','$2a$10$jhUeHgY6hOQZBmNvmrqLzOEya9vLho9Xs9OHHmXQm.A28KghmLrsq','CUSTOMER',1,'0900000001','Hà Nội','2026-07-29 15:05:00');
/*!40000 ALTER TABLE `users` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-10-13  8:13:36
