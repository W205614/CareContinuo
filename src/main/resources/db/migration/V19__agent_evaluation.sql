alter table agent_job drop constraint agent_job_status_check;
alter table agent_job add constraint agent_job_status_check
    check (status in ('QUEUED', 'RUNNING', 'READY', 'CONFLICT', 'FAILED', 'STALE', 'RESOLVED', 'NO_ACTION'));

create table agent_model_attempt (
    job_id bigint primary key references agent_job(id),
    requested_model text,
    returned_model text,
    request_id text,
    elapsed_ms integer check (elapsed_ms >= 0),
    input_tokens integer check (input_tokens >= 0),
    output_tokens integer check (output_tokens >= 0),
    cached_input_tokens integer check (cached_input_tokens between 0 and input_tokens),
    cache_write_tokens integer check (cache_write_tokens between 0 and input_tokens),
    reasoning_tokens integer check (reasoning_tokens between 0 and output_tokens),
    result_code text not null,
    recorded_at timestamptz not null default now()
);

create table agent_candidate_feedback (
    job_id bigint not null references agent_job(id),
    candidate_index integer not null check (candidate_index between 0 and 11),
    actor_id bigint not null references app_user(id),
    decision text not null check (decision in ('USED', 'EDITED', 'DISMISSED')),
    revision_id bigint unique references followup_revision(id),
    recorded_at timestamptz not null default now(),
    primary key (job_id, candidate_index),
    check ((decision = 'DISMISSED') = (revision_id is null))
);
