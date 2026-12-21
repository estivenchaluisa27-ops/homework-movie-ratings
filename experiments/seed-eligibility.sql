-- Demo seed for the rating experiments (development database `cinema`).
-- Resets ratings and purchases, then inserts four screenings that already started
-- (VIP auditorium 3) with one confirmed purchase for each of the five customers.

delete from movie_rating;
delete from ticket_purchase_seat;
delete from ticket_purchase;

insert into screening (movie_id, auditorium_id, starts_at)
select movie.id, 3, timestamptz '2026-12-18 18:00:00-05' + (movie.id * interval '1 hour')
from movie
where movie.id in (1, 2, 3, 4)
on conflict (auditorium_id, starts_at) do nothing;

insert into ticket_purchase (id, customer_id, screening_id, total, status, purchased_at)
select gen_random_uuid(),
       customer.id,
       screening.id,
       12.00,
       'CONFIRMED',
       timestamptz '2026-12-18 10:00:00-05'
from screening
join movie on movie.id = screening.movie_id
cross join customer
where screening.auditorium_id = 3
  and movie.id in (1, 2, 3, 4)
  and screening.starts_at = timestamptz '2026-12-18 18:00:00-05' + (movie.id * interval '1 hour')
  and customer.id between 1 and 5;
