<?php
namespace addons\apptvhome\controller;
use think\Db;
use think\Cache;
class Schema
{
    private static function ensureColumn($table, $column, $definition)
    {
        $table = preg_replace('/[^a-zA-Z0-9_]/', '', (string)$table);
        $column = preg_replace('/[^a-zA-Z0-9_]/', '', (string)$column);
        $rows = Db::query("SHOW COLUMNS FROM `".$table."` WHERE Field = '".$column."'");
        if (empty($rows)) {
            Db::execute("ALTER TABLE `".$table."` ADD COLUMN `".$column."` ".$definition);
            return true;
        }
        return false;
    }

    /** Expand the AppleCMS message body column without touching existing data. */
    private static function ensureTextColumn($table, $column)
    {
        $table = preg_replace('/[^a-zA-Z0-9_]/', '', (string)$table);
        $column = preg_replace('/[^a-zA-Z0-9_]/', '', (string)$column);
        $rows = Db::query("SHOW COLUMNS FROM `".$table."` WHERE Field = '".$column."'");
        if (empty($rows)) return false;
        $type = strtolower(isset($rows[0]['Type']) ? (string)$rows[0]['Type'] : '');
        if (in_array($type, array('text','mediumtext','longtext'), true)) return false;
        Db::execute("ALTER TABLE `".$table."` MODIFY `".$column."` TEXT NOT NULL");
        return true;
    }
    public static function ensure()
    {
        static $ready = false;
        if ($ready) return;
        if (Cache::get('apptvhome_schema_ready_v16')) { $ready = true; return; }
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
            content mediumtext, card_code varchar(120) NOT NULL DEFAULT '', notice_type varchar(30) NOT NULL DEFAULT 'normal',
            audience varchar(30) NOT NULL DEFAULT 'all', is_top tinyint(1) NOT NULL DEFAULT 0,
            force_popup tinyint(1) NOT NULL DEFAULT 0, popup_interval int(11) NOT NULL DEFAULT 0, notice_version int(11) NOT NULL DEFAULT 1,
            status tinyint(1) NOT NULL DEFAULT 1, start_at int(11) NOT NULL DEFAULT 0,
            end_at int(11) NOT NULL DEFAULT 0, created_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), KEY idx_status_time (status,start_at,end_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_device (
            id bigint(20) NOT NULL AUTO_INCREMENT, user_id int(11) NOT NULL,
            device_key varchar(128) NOT NULL, device_name varchar(120) NOT NULL DEFAULT '',
            status tinyint(1) NOT NULL DEFAULT 1, first_seen int(11) NOT NULL DEFAULT 0,
            last_seen int(11) NOT NULL DEFAULT 0, last_active int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            UNIQUE KEY uk_user_device (user_id,device_key), KEY idx_device (device_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_session (
            id bigint(20) NOT NULL AUTO_INCREMENT, user_id int(11) NOT NULL,
            token_hash char(64) NOT NULL, device_name varchar(120) NOT NULL DEFAULT '',
            created_at int(11) NOT NULL DEFAULT 0, last_seen int(11) NOT NULL DEFAULT 0,
            status tinyint(1) NOT NULL DEFAULT 1, PRIMARY KEY (id),
            UNIQUE KEY uk_token_hash (token_hash), KEY idx_user_active (user_id,status,created_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_registration (
            user_id int(11) NOT NULL, device_key varchar(128) NOT NULL DEFAULT '',
            created_at int(11) NOT NULL DEFAULT 0, gift_days int(11) NOT NULL DEFAULT 0,
            register_ip varchar(64) NOT NULL DEFAULT '', PRIMARY KEY (user_id),
            KEY idx_device (device_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_registration_lock (
            device_key varchar(128) NOT NULL, updated_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (device_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_registration_reservation (
            id bigint(20) NOT NULL AUTO_INCREMENT, device_key varchar(128) NOT NULL,
            reservation_token char(64) NOT NULL, user_name varchar(80) NOT NULL DEFAULT '',
            user_id int(11) NOT NULL DEFAULT 0, status tinyint(1) NOT NULL DEFAULT 0,
            created_at int(11) NOT NULL DEFAULT 0, expires_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), UNIQUE KEY uk_reservation_token (reservation_token),
            KEY idx_device_status_expiry (device_key,status,expires_at),
            KEY idx_user_device (user_id,device_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_rate_limit (
            bucket_key char(64) NOT NULL, window_start int(11) NOT NULL DEFAULT 0,
            hits int(11) NOT NULL DEFAULT 0, updated_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (bucket_key), KEY idx_updated (updated_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_email_rate (
            email_hash char(64) NOT NULL, last_sent int(11) NOT NULL DEFAULT 0,
            reserved_until int(11) NOT NULL DEFAULT 0, reservation_token char(64) NOT NULL DEFAULT '',
            updated_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (email_hash),
            KEY idx_updated (updated_at), KEY idx_reserved (reserved_until)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_log (
            id bigint(20) NOT NULL AUTO_INCREMENT, admin_id int(11) NOT NULL DEFAULT 0,
            action varchar(80) NOT NULL DEFAULT '', target varchar(120) NOT NULL DEFAULT '',
            detail text, created_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            KEY idx_created (created_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_email_diagnostic (
            id bigint(20) NOT NULL AUTO_INCREMENT, event_type varchar(32) NOT NULL DEFAULT '',
            result_code int(11) DEFAULT NULL, message varchar(240) NOT NULL DEFAULT '',
            duration_ms int(11) NOT NULL DEFAULT 0, exception varchar(120) NOT NULL DEFAULT '',
            location varchar(160) NOT NULL DEFAULT '', created_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), KEY idx_created (created_at), KEY idx_event_created (event_type,created_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_update_release (
            id tinyint(1) NOT NULL, version_name varchar(40) NOT NULL DEFAULT '',
            version_code bigint(20) NOT NULL DEFAULT 0, apk_path varchar(512) NOT NULL DEFAULT '',
            apk_sha256 char(64) NOT NULL DEFAULT '', apk_size bigint(20) NOT NULL DEFAULT 0,
            release_notes mediumtext, force_update tinyint(1) NOT NULL DEFAULT 0,
            min_version_code bigint(20) NOT NULL DEFAULT 0, status tinyint(1) NOT NULL DEFAULT 0,
            published_at int(11) NOT NULL DEFAULT 0, updated_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), KEY idx_status_version (status,version_code)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_update_history (
            id bigint(20) NOT NULL AUTO_INCREMENT, version_name varchar(40) NOT NULL DEFAULT '',
            version_code bigint(20) NOT NULL DEFAULT 0, apk_path varchar(512) NOT NULL DEFAULT '',
            apk_sha256 char(64) NOT NULL DEFAULT '', apk_size bigint(20) NOT NULL DEFAULT 0,
            release_notes mediumtext, force_update tinyint(1) NOT NULL DEFAULT 0,
            min_version_code bigint(20) NOT NULL DEFAULT 0, status tinyint(1) NOT NULL DEFAULT 0,
            published_at int(11) NOT NULL DEFAULT 0, updated_at int(11) NOT NULL DEFAULT 0,
            archive_reason varchar(80) NOT NULL DEFAULT '', archived_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), KEY idx_version (version_code), KEY idx_archived (archived_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_update_token (
            id bigint(20) NOT NULL AUTO_INCREMENT, token_hash char(64) NOT NULL,
            release_id tinyint(1) NOT NULL DEFAULT 1, device_hash char(64) NOT NULL,
            ip_hash char(64) NOT NULL DEFAULT '', active_requests int(11) NOT NULL DEFAULT 0,
            expires_at int(11) NOT NULL DEFAULT 0, active_until int(11) NOT NULL DEFAULT 0,
            request_count int(11) NOT NULL DEFAULT 0, bytes_reserved bigint(20) NOT NULL DEFAULT 0,
            status tinyint(1) NOT NULL DEFAULT 1, created_at int(11) NOT NULL DEFAULT 0,
            last_seen int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            UNIQUE KEY uk_token_hash (token_hash), KEY idx_device_active (device_hash,status,active_until), KEY idx_ip_active (ip_hash,status,active_until),
            KEY idx_expires (expires_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_update_usage (
            usage_day char(10) NOT NULL, scope_type varchar(12) NOT NULL,
            scope_key char(64) NOT NULL, bytes_reserved bigint(20) NOT NULL DEFAULT 0,
            request_count int(11) NOT NULL DEFAULT 0, updated_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (usage_day,scope_type,scope_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_update_log (
            id bigint(20) NOT NULL AUTO_INCREMENT, event varchar(32) NOT NULL DEFAULT '',
            ip_hash char(64) NOT NULL DEFAULT '', device_hash char(64) NOT NULL DEFAULT '',
            bytes bigint(20) NOT NULL DEFAULT 0, detail varchar(255) NOT NULL DEFAULT '',
            created_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            KEY idx_event_ip_time (event,ip_hash,created_at),
            KEY idx_event_device_time (event,device_hash,created_at),
            KEY idx_created (created_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_update_policy (
            id tinyint(1) NOT NULL, enabled tinyint(1) NOT NULL DEFAULT 1,
            check_ip_10m int(11) NOT NULL DEFAULT 10, grant_ip_1m int(11) NOT NULL DEFAULT 5,
            grant_device_10m int(11) NOT NULL DEFAULT 3, ip_daily_bytes bigint(20) NOT NULL DEFAULT 524288000,
            device_daily_bytes bigint(20) NOT NULL DEFAULT 1073741824,
            global_daily_bytes bigint(20) NOT NULL DEFAULT 21474836480,
            max_ip_concurrent int(11) NOT NULL DEFAULT 2, max_global_concurrent int(11) NOT NULL DEFAULT 3,
            token_ttl int(11) NOT NULL DEFAULT 300, updated_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_stat_event (
            id bigint(20) NOT NULL AUTO_INCREMENT, event_type varchar(24) NOT NULL,
            event_key char(64) NOT NULL, user_id int(11) NOT NULL DEFAULT 0,
            vod_id int(11) NOT NULL DEFAULT 0, source varchar(64) NOT NULL DEFAULT '',
            ad_slot varchar(32) NOT NULL DEFAULT '', created_at int(11) NOT NULL DEFAULT 0,
            PRIMARY KEY (id), UNIQUE KEY uk_event_key (event_key),
            KEY idx_type_time (event_type,created_at), KEY idx_vod_time (vod_id,created_at),
            KEY idx_slot_time (ad_slot,created_at), KEY idx_user_time (user_id,created_at), KEY idx_created (created_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_stat_daily (
            stat_day char(10) NOT NULL, event_type varchar(24) NOT NULL,
            dimension varchar(80) NOT NULL DEFAULT '', event_count bigint(20) NOT NULL DEFAULT 0,
            updated_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (stat_day,event_type,dimension),
            KEY idx_type_day (event_type,stat_day)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        // AppleCMS stores sent mail bodies in msg.msg_content. HTML templates exceed
        // the stock VARCHAR(255); widen it once while preserving existing records.
        self::ensureTextColumn($p.'msg','msg_content');
        // Idempotent upgrades: verify each column before altering. A failed
        // migration must abort instead of caching a partially upgraded schema.
        self::ensureColumn($p.'apptvhome_notice','card_code',"varchar(120) NOT NULL DEFAULT '' AFTER content");
        // Existing notices remain visible on the homepage; new notices can opt in individually.
        self::ensureColumn($p.'apptvhome_notice','home_display',"tinyint(1) NOT NULL DEFAULT 1 AFTER audience");
        self::ensureColumn($p.'apptvhome_notice','force_popup',"tinyint(1) NOT NULL DEFAULT 0 AFTER is_top");
        self::ensureColumn($p.'apptvhome_notice','popup_interval',"int(11) NOT NULL DEFAULT 0 AFTER force_popup");
        self::ensureColumn($p.'apptvhome_notice','notice_version',"int(11) NOT NULL DEFAULT 1 AFTER popup_interval");
        Db::execute("CREATE TABLE IF NOT EXISTS ".$p."apptvhome_notice_ack (
            id bigint(20) NOT NULL AUTO_INCREMENT, notice_id int(11) NOT NULL, user_id int(11) NOT NULL,
            notice_version int(11) NOT NULL DEFAULT 1, acknowledged_at int(11) NOT NULL DEFAULT 0,
            next_popup_at int(11) NOT NULL DEFAULT 0, PRIMARY KEY (id),
            UNIQUE KEY uk_notice_user (notice_id,user_id), KEY idx_user_next (user_id,next_popup_at)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        // Keep formal VIP and experience membership expiry timestamps independent.
        $vipExpiryAdded = self::ensureColumn($p.'apptvhome_member','vip_expires_at',"int(11) NOT NULL DEFAULT 0 AFTER member_type");
        $experienceExpiryAdded = self::ensureColumn($p.'apptvhome_member','experience_expires_at',"int(11) NOT NULL DEFAULT 0 AFTER vip_expires_at");
        if ($vipExpiryAdded || $experienceExpiryAdded) {
            // One-time compatibility migration: preserve the old single expiry according to its stored type.
            Db::execute("UPDATE ".$p."apptvhome_member m LEFT JOIN ".$p."user u ON u.user_id=m.user_id SET m.experience_expires_at=IF(m.member_type='experience',IFNULL(u.user_end_time,0),m.experience_expires_at), m.vip_expires_at=IF(m.member_type='experience',m.vip_expires_at,IFNULL(u.user_end_time,0))");
            // Keep AppleCMS native VIP fields reserved for formal VIP only.
            Db::execute("UPDATE ".$p."user u INNER JOIN ".$p."apptvhome_member m ON m.user_id=u.user_id SET u.group_id='2',u.user_end_time=0 WHERE m.member_type='experience' AND m.vip_expires_at=0 AND m.experience_expires_at>0");
        }
        // Migration: separate real authenticated app activity from the older login/bind timestamp.
        self::ensureColumn($p.'apptvhome_device','last_active',"int(11) NOT NULL DEFAULT 0 AFTER last_seen");
        self::ensureColumn($p.'apptvhome_card','remark',"varchar(255) NOT NULL DEFAULT '' AFTER batch_no");
        try {
            Db::name('apptvhome_update_policy')->insert(array('id'=>1));
        } catch (\Exception $e) { }
        Db::name('apptvhome_update_log')->where('created_at','<',time()-30*86400)->delete();
        Db::name('apptvhome_update_token')->where('expires_at','<',time()-86400)->delete();
        Db::name('apptvhome_update_usage')->where('usage_day','<',date('Y-m-d',time()-30*86400))->delete();
        Db::name('apptvhome_stat_event')->where('created_at','<',time()-90*86400)->delete();
        Cache::set('apptvhome_schema_ready_v16', 1, 86400);
        $ready = true;
    }
}
