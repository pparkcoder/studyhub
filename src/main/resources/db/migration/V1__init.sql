CREATE TABLE `cafe` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_date` datetime(6) DEFAULT NULL,
  `last_modified_date` datetime(6) DEFAULT NULL,
  `address` varchar(100) NOT NULL,
  `close_time` time NOT NULL,
  `latitude` double NOT NULL,
  `longitude` double NOT NULL,
  `name` varchar(50) NOT NULL,
  `open_time` time NOT NULL,
  `owner_id` bigint NOT NULL,
  `region` varchar(20) NOT NULL,
  `status` enum('ACTIVE','DELETED') DEFAULT NULL,
  `region_code` varchar(5) NOT NULL COMMENT '시/군/구 코드',
  PRIMARY KEY (`id`),
  CONSTRAINT `cafe_chk_1` CHECK ((`status` between 0 and 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `cafe_image` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_date` datetime(6) DEFAULT NULL,
  `last_modified_date` datetime(6) DEFAULT NULL,
  `image_url` varchar(255) NOT NULL,
  `sort_order` int NOT NULL,
  `cafe_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKdoop5rm3vx2bn2x2wp5abjc3v` (`cafe_id`),
  CONSTRAINT `FKdoop5rm3vx2bn2x2wp5abjc3v` FOREIGN KEY (`cafe_id`) REFERENCES `cafe` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `member` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_date` datetime(6) DEFAULT NULL,
  `last_modified_date` datetime(6) DEFAULT NULL,
  `email` varchar(50) NOT NULL,
  `nickname` varchar(20) NOT NULL,
  `password` varchar(255) NOT NULL,
  `role` enum('MEMBER','OWNER') NOT NULL,
  `status` enum('ACTIVE','WITHDRAWN') NOT NULL,
  `username` varchar(20) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKgc3jmn7c2abyo3wf6syln5t2i` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `reservation` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `cafe_id` bigint DEFAULT NULL,
  `duration` enum('EIGHT_HOURS','FOUR_HOURS','ONE_HOUR','SIX_HOURS','TWELVE_HOURS','TWO_HOURS') DEFAULT NULL,
  `end_time` datetime(6) DEFAULT NULL,
  `member_id` bigint DEFAULT NULL,
  `seat_id` bigint DEFAULT NULL,
  `start_time` datetime(6) DEFAULT NULL,
  `status` enum('CANCELLED','RESERVED') DEFAULT NULL,
  `previous_seat_id` bigint DEFAULT NULL,
  `seat_number` varchar(255) DEFAULT NULL,
  `previous_seat_number` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `seat` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_date` datetime(6) DEFAULT NULL,
  `last_modified_date` datetime(6) DEFAULT NULL,
  `seat_number` varchar(10) NOT NULL,
  `cafe_id` bigint DEFAULT NULL,
  `status` enum('AVAILABLE','DISABLED') NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKrqhx1e65iti7i5yatr2fge2ls` (`cafe_id`),
  CONSTRAINT `FKrqhx1e65iti7i5yatr2fge2ls` FOREIGN KEY (`cafe_id`) REFERENCES `cafe` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;