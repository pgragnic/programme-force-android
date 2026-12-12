-- Rapports de plantage gardés 90 jours (Philippe, 12 décembre 2026 : « 2. Oui ») :
-- à chaque nouveau rapport, ceux de plus de 90 jours sont effacés (pas besoin de tâche planifiée). Relançable sans risque.
create index if not exists plantages_created_at on public.plantages (created_at);

create or replace function prive.purge_plantages() returns trigger language plpgsql security definer set search_path = '' as $fn$
begin
  delete from public.plantages where created_at < now() - interval '90 days';
  return null;
end $fn$;

drop trigger if exists purge_plantages on public.plantages;
create trigger purge_plantages after insert on public.plantages for each statement execute function prive.purge_plantages();

-- rattrapage immédiat
delete from public.plantages where created_at < now() - interval '90 days';
