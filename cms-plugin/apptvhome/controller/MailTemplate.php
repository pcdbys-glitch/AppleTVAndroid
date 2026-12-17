<?php
namespace addons\\apptvhome\\controller;

/**
 * Keep legacy plain-text custom templates readable while sending HTML mail.
 * Existing HTML templates are returned unchanged.
 */
class MailTemplate
{
    public static function normalize($body)
    {
        $body = trim((string)$body);
        if ($body === '') return $body;
        if (preg_match('/<(?:!doctype|html|body|table|div|p|br|h[1-6]|section|span)\\b/i', $body)) return $body;

        // Escape literal text, then restore only supported ThinkPHP template variables.
        $safe = htmlspecialchars($body, ENT_QUOTES, 'UTF-8');
        $safe = preg_replace_callback('/&#123;\\$([a-zA-Z_][a-zA-Z0-9_]*)&#125;/', function ($m) {
            return '{$' . $m[1] . '}';
        }, $safe);
        $safe = nl2br($safe, false);

        return '<!doctype html><html><body style="margin:0;padding:32px 12px;background:#f4f6fa;font-family:Arial,Helvetica,sans-serif;color:#26364d;">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="border-collapse:collapse;"><tr><td align="center">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border:1px solid #e7edf5;border-radius:14px;border-collapse:separate;overflow:hidden;">'
            . '<tr><td style="padding:25px 30px;border-bottom:1px solid #edf1f6;"><strong style="font-size:21px;color:{$accent_color};">{$brand_name}</strong><div style="margin-top:5px;color:#8a96a8;font-size:11px;letter-spacing:1px;">ACCOUNT SERVICE</div></td></tr>'
            . '<tr><td style="padding:26px 30px;font-size:15px;line-height:1.9;">' . $safe . '</td></tr>'
            . '<tr><td style="padding:14px 30px;background:#fafbfd;border-top:1px solid #edf1f6;font-size:11px;color:#98a2b1;">此邮件由 {$site_name} 自动发送，请勿直接回复。</td></tr>'
            . '</table></td></tr></table></body></html>';
    }
}
