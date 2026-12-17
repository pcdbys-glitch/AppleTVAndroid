<?php
namespace app\\validate;

/**
 * Compatibility bridge for AppleCMS V10.
 *
 * The native Msg model calls Loader::validate('Msg'), which resolves
 * app\\validate\\Msg in ThinkPHP 5. The native AppleCMS validator is
 * stored at app\\common\\validate\\Msg, so expose it at the expected
 * namespace without changing its validation rules.
 */
if (!class_exists(__NAMESPACE__ . '\\\\Msg', false)) {
    class Msg extends \\app\\common\\validate\\Msg
    {
    }
}
