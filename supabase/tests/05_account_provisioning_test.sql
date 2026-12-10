BEGIN;
SET LOCAL plpgsql.check_asserts = on;

DO $$
DECLARE
    coordinator UUID := '22222222-2222-2222-2222-222222222222';
    caregiver UUID := '11111111-1111-1111-1111-111111111111';
    old_id UUID;
    next_id UUID;
    address TEXT := 'new-donor@example.test';
    secret_hash TEXT := repeat('a', 64);
    rotated_hash TEXT := repeat('b', 64);
BEGIN
    ASSERT NOT has_function_privilege('authenticated', 'public.issue_app_account(uuid,text,text,text,text,uuid)', 'EXECUTE');
    ASSERT NOT has_function_privilege('anon', 'public.check_app_activation(text,text)', 'EXECUTE');
    BEGIN
        PERFORM public.issue_app_account(caregiver, address, 'QA', 'donor', secret_hash);
        RAISE EXCEPTION 'Non-coordinator was allowed to issue an account';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    BEGIN
        INSERT INTO auth.users (id, email) VALUES (gen_random_uuid(), 'no-issuance@example.test');
        RAISE EXCEPTION 'Account was created without issuance';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;

    PERFORM public.issue_app_account(coordinator, address, 'QA nhà hảo tâm', 'donor', secret_hash);
    old_id := (public.check_app_activation(address, secret_hash)->>'issuanceId')::UUID;
    ASSERT old_id IS NOT NULL;
    PERFORM public.issue_app_account(coordinator, address, 'QA nhà hảo tâm', 'donor', rotated_hash, old_id);
    ASSERT public.check_app_activation(address, secret_hash)->>'status' = 'invalid';
    next_id := (public.check_app_activation(address, rotated_hash)->>'issuanceId')::UUID;
    ASSERT next_id IS NOT NULL AND next_id <> old_id;
    BEGIN
        PERFORM public.cancel_app_issuance(coordinator, old_id);
        RAISE EXCEPTION 'Stale issuance was cancelled';
    EXCEPTION WHEN no_data_found THEN NULL;
    END;

    INSERT INTO auth.users (id, email) VALUES (next_id, address);
    ASSERT (SELECT role FROM public.profiles WHERE id = next_id) = 'donor';
    ASSERT public.check_app_activation(address, rotated_hash)->>'status' = 'invalid';
    ASSERT NOT EXISTS (
        SELECT 1 FROM account_provisioning.issuances i WHERE i.id = next_id AND i.secret_hash IS NOT NULL
    );
    ASSERT (public.list_app_accounts(coordinator, address, 0)->'accounts'->0->>'status') = 'active';
    BEGIN
        PERFORM public.issue_app_account(coordinator, address, 'QA', 'volunteer', secret_hash);
        RAISE EXCEPTION 'Existing account was overwritten';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;

    PERFORM public.issue_app_account(coordinator, 'expiry@example.test', 'QA', 'caregiver', secret_hash);
    UPDATE account_provisioning.issuances SET expires_at = now() - interval '1 second' WHERE email = 'expiry@example.test';
    ASSERT public.check_app_activation('expiry@example.test', secret_hash)->>'status' = 'invalid';
    ASSERT public.list_app_accounts(coordinator, 'expiry@', 0)->'accounts'->0->>'status' = 'expired';
    PERFORM public.cancel_app_issuance(coordinator,
        (SELECT id FROM account_provisioning.issuances WHERE email = 'expiry@example.test'));
    ASSERT public.check_app_activation('expiry@example.test', secret_hash)->>'status' = 'invalid';

    PERFORM public.issue_app_account(coordinator, 'limit@example.test', 'QA', 'volunteer', secret_hash);
    FOR i IN 1..8 LOOP
        ASSERT public.check_app_activation('limit@example.test', rotated_hash)->>'status' = 'invalid';
    END LOOP;
    ASSERT public.check_app_activation('limit@example.test', secret_hash)->>'status' = 'limited';
    UPDATE account_provisioning.issuances SET window_started_at = now() - interval '16 minutes'
    WHERE email = 'limit@example.test';
    ASSERT public.check_app_activation('limit@example.test', secret_hash)->>'status' = 'ready';
    RAISE NOTICE 'Account provisioning checks passed';
END;
$$;

ROLLBACK;
