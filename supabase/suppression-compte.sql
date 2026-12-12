-- Programme Force : suppression de compte par l'utilisateur lui-même (exigence Google Play).
-- À coller dans SQL Editor → New query → Run (relançable sans risque).
-- Efface le compte connecté ; ses séances, journées, réglages, bilans, données du coach et programmes partent avec (on delete cascade).
-- Revue du 12 décembre 2026 (point A5, accord de Philippe « GO pour le tout ! ») : ses avis (table retours, gardés jusque-là sans le
-- compte, avec leur texte et l'adresse de contact) sont supprimés aussi.
create or replace function public.supprimer_mon_compte() returns void
language plpgsql security definer set search_path = '' as $fn$
begin
  if auth.uid() is null then raise exception 'Non connecté'; end if;
  delete from public.retours where user_id = auth.uid();
  delete from auth.users where id = auth.uid();
end $fn$;
revoke all on function public.supprimer_mon_compte() from public, anon;
grant execute on function public.supprimer_mon_compte() to authenticated;
