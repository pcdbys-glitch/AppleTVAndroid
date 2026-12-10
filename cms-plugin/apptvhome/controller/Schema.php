<?php
namespace addons\apptvhome\controller;
use think\Db;
use think\Cache;
class Schema
{
    public static function ensure()
    {
        static $ready = false;
        if ($ready) return;
        if (Cache::get('apptvhome_schema_ready')) { $ready = true; return; }
        $prefix = config('database.prefix');
        if (!is_string($prefix)) $prefix = 'mac_';
        $p = preg_replace('/[^a-zA-Z0-9_]/', '', $prefix);
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_card (
            id int(11) NOT NULL AUTO_INCREMENT, batch_no varchar(40) NOT NULL DEFAULT '',
            code varchar(80) NOT NULL, card_type varchar(20) NOT NULL DEFAULT 'vip',
            days int(11) NOT NULL DEFAULT 0, max_uses int(11) NOT NULL DEFAULT 1,
            used_count int(11) NOT NULL DEFAULT 0, per_user_limit int(11) NOT NULL DEFAULT 1,
            valid_from int(11) NOT NULL DEFAULT 0, valid_until int(11) NOT NULL DEFAULT 0,
            status tinyint(1) NOT NULL DEFAULT 1, created_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), UNIQUE KEY uk_code (code), KEY idx_batch (batch_no)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_redeem (
            id bigint(20) NOT NULL AUTO_INCREMENT, card_id int(11) NOT NULL, user_id int(11) NOT NULL,
            card_code varchar(80) NOT NULL, card_type varchar(20) NOT NULL DEFAULT 'vip',
            days int(11) NOT NULL DEFAULT 0, expires_at int(11) NOT NULL DEFAULT 0,
            created_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            KEY idx_user_card (user_id,card_id), KEY idx_created (created_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_member (
            user_id int(11) NOT NULL, member_type varchar(20) NOT NULL DEFAULT 'vip',
            device_limit int(11) NOT NULL DEFAULT 0, updated_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (user_id)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_notice (
            id int(11) NOT NULL AUTO_INCREMENT, title varchar(200) NOT NULL DEFAULT '',
            content mediumtext, notice_type varchar(30) NOT NULL DEFAULT 'normal',
            audience varchar(30) NOT NULL DEFAULT 'all', is_top tinyint(1) NOT NULL DEFAULT 0,
            status tinyint(1) NOT NULL DEFAULT 1, start_at int(11) NOT NULL DEFAULT 0,
            end_at int(11) NOT NULL DEFAULT 0, created_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), KEY idx_status_time (status,start_at,end_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_device (
            id bigint(20) NOT NULL AUTO_INCREMENT, user_id int(11) NOT NULL,
            device_key varchar(128) NOT NULL, device_name varchar(120) NOT NULL DEFAULT '',
            status tinyint(1) NOT NULL DEFAULT 1, first_seen int(11) NOT NULL DEFAULT 0,
            last_seen int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            UNIQUE KEY uk_user_device (user_id,device_key), KEY idx_device (device_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_registration (
            user_id int(11) NOT NULL, device_key varchar(128) NOT NULL DEFAULT '',
            created_at int(11) NOT NULL DEFAULT 0, gift_days int(11) NOT NULL DEFAULT 0,
            register_ip varchar(64) NOT NULL DEFAULT '', PRIMARY KEY (user_id),
            KEY idx_device (device_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_log (
            id bigint(20) NOT NULL AUTO_INCREMENT, admin_id int(11) NOT NULL DEFAULT 0,
            action varchar(80) NOT NULL DEFAULT '', target varchar(120) NOT NULL DEFAULT '',
            detail text, created_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            KEY idx_created (created_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Cache::set('apptvhome_schema_ready', 1, 86400);
        $ready = true;
    }
}
