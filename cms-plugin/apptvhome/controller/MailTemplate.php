<?php
namespace addons\apptvhome\controller;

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

        // Older saves may contain a complete HTML document escaped as entities.
        // Decode exactly one layer only when the document root itself is escaped.
        if (preg_match('/^&lt;(?:!doctype|html|head|body|table|div|p)\\b/i', $body)) {
            $decoded = html_entity_decode($body, ENT_QUOTES | ENT_HTML5, 'UTF-8');
            if (preg_match('/<(?:!doctype|html|head|body|table|div|p)\\b/i', $decoded)) {
                $body = $decoded;
            }
        }

        if (preg_match('/<(?:!doctype|html|head|body|table|div|p|br|h[1-6]|section|span)\\b/i', $body)) return $body;

        // Escape literal text while preserving ThinkPHP variables such as {$code}.
        $safe = htmlspecialchars($body, ENT_QUOTES, 'UTF-8');
        $safe = preg_replace('/\{\$code\}/', '<span style="display:inline-block;margin:8px 0;padding:12px 24px;background:#eef3fb;border-radius:9px;color:#245fb5;font-size:26px;font-weight:700;letter-spacing:5px;">{$code}</span>', $safe);
        $safe = nl2br($safe, false);

        return '<!doctype html><html><body style="margin:0;padding:32px 12px;background:#f4f6fa;font-family:Arial,Helvetica,sans-serif;color:#26364d;">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="border-collapse:collapse;"><tr><td align="center">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border:1px solid #e7edf5;border-radius:14px;border-collapse:separate;overflow:hidden;">'
            . '<tr><td style="padding:26px 30px;font-size:15px;line-height:1.9;">' . $safe . '</td></tr>'
            . '</table></td></tr></table></body></html>';
    }
}
