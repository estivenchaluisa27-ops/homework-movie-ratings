create table movie_rating (
    id uuid primary key,
    movie_id bigint not null references movie (id),
    customer_id bigint not null references customer (id),
    stars integer not null check (stars between 1 and 5),
    rated_at timestamptz not null,
    unique (movie_id, customer_id)
);

create index movie_rating_movie_id_index on movie_rating (movie_id);
