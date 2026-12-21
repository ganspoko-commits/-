-- Этап 15: четыре новые регулировки управления в спецификации серверной проверки баланса.
-- Применяется один раз; повторный запуск безопасен.
do $do$
declare
    def text;
begin
    def := pg_get_functiondef('pupu_private.valid_balance(jsonb,jsonb)'::regprocedure);
    if position('jog_default' in def) > 0 then
        return;
    end if;
    if position('"stick_run":[0.65,0.3,0.85],' in def) = 0 then
        raise exception 'spec fragment not found';
    end if;
    def := replace(def, '"stick_run":[0.65,0.3,0.85],',
        '"stick_run":[0.65,0.3,0.85],"stick_walk":[0.5,0.1,0.9],"jog_default":[0,0,1],"cam_follow":[0,0,4],"foot_lock":[1,0,1],');
    execute def;
end
$do$;
