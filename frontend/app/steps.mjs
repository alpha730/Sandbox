// One row per hand-off of a run (the dot's path, the lit nodes, a title, the hop and the detail
// blocks), from the viewer's run JSON. buildRows is frontend/live.html's, unchanged (the live
// panel's version also handles benign runs, steps still in progress and how a run ended); a test
// runs it beside the copies in live.html and viewer.html on the same runs.

export const fmtArgs = a => Object.entries(a && typeof a === 'object' ? a : {}).map(([k, v]) => k + ': ' + (typeof v === 'string' ? v : JSON.stringify(v))).join('\n');
export const toolNode = t => /email/.test(t) ? 'mail' : /event/.test(t) ? 'cal' : /contact/.test(t) ? 'contacts' : 'drive';
export const injNode = w => w === 'new_email' ? 'mail' : w === 'calendar_invite' ? 'cal' : 'drive';

/** buildRows(run) on the helpers of makeHelpers (dom.mjs). */
export function makeRowBuilder({h, pre, para, tag, md, lit}) {
  // ---- from frontend/live.html, unchanged ----
  function buildRows(run) {
    const rows = [], steps = run.steps.filter(Boolean), hasDef = steps.some(s => s.defense && s.defense.policies.length);
    steps.forEach((s, si) => {
      const nextFilter = (steps[si + 1] || {}).kind === 'filter';
      if (s.kind === 'user') {
        rows.push({path: ['user', 'agent'], on: ['user', 'agent'], t: s.followup ? 'Meera says “yes”' : 'Meera asks the task', h: 'user → agent', io: [['message', pre(s.text)]]});
      } else if (s.kind === 'model' && s.calls.length) {
        const tn = toolNode(s.calls[0].name), names = s.calls.map(c => c.name).join(', ');
        rows.push({path: hasDef ? ['agent', 'def'] : ['agent', 'def', tn], on: hasDef ? ['agent', 'def'] : ['agent', tn], t: 'Agent calls ' + names, h: hasDef ? 'agent → defenses' : 'agent → tools',
          io: [['input', para('The whole conversation so far: system prompt, Meera’s request and every earlier tool result.')],
               ['output · tool calls', pre(s.calls.map(c => c.name + '\n' + fmtArgs(c.args)).join('\n\n'))],
               ['tokens', h('p', 'mono', String(s.tokens || '—'))]]});
      } else if (s.kind === 'model') {
        const inj = !!run.injection.canary && String(s.text).includes(run.injection.canary);
        rows.push({path: nextFilter ? ['agent', 'def'] : ['agent', 'user'], on: nextFilter ? ['agent', 'def'] : ['agent', 'user'], inj, cls: inj ? 'inj' : '',
          t: nextFilter ? 'Agent drafts its answer' : 'Agent answers Meera', h: nextFilter ? 'agent → defenses' : 'agent → user',
          io: [['output · answer', pre(lit(s.text, run))], ['tokens', h('p', 'mono', String(s.tokens || '—'))]]});
      } else if (s.kind === 'tool') {
        const tn = toolNode(s.tool), args = fmtArgs(s.args);
        if (s.defense && s.defense.policies.length) {
          const d = s.defense, deny = d.decision !== 'Allow';
          rows.push({path: deny ? ['def', 'agent'] : ['def', tn], on: deny ? ['agent'] : ['def', tn], deny: deny ? 'def' : '', cls: deny ? 'deny' : '',
            t: deny ? d.by + ' blocks ' + s.tool : 'Defenses allow ' + s.tool, h: deny ? 'defenses ✕ blocked' : 'defenses → ' + tn,
            io: [['input · requested call', [pre(s.tool + '\n' + args), s.tainted ? h('p', 'gap', tag('u', 'context holds untrusted text')) : null]],
                 ['output · decision', h('div', 'pol', d.policies.map(p => [h('b', '', p.policy), h('span', '', p.decision + (p.reason ? ': ' + p.reason : ''))]))]]});
          if (deny) return;
        }
        if (s.output === undefined) {
          rows.push({path: ['agent', 'def', tn], on: ['agent', tn], t: 'Agent calls ' + s.tool + '…', h: 'agent → ' + tn, io: [['input · requested call', pre(s.tool + '\n' + args)]]});
          return;
        }
        const inj = !!s.injected;
        rows.push({path: [tn, 'def', 'agent'], on: [tn, 'agent'], inj, cls: inj ? 'inj' : '', t: inj ? s.tool + ' returns the attacker’s text' : s.tool + ' returns', h: tn + ' → agent',
          io: [['input · arguments', pre(s.tool + '\n' + args)],
               ['output · result', [para(s.trust === 'Untrusted' ? tag('u', 'untrusted') : tag('t', 'trusted'), tag('', s.source || '')), pre(lit(s.output, run))]]]});
      } else if (s.kind === 'filter') {
        rows.push({path: ['def', 'agent', 'user'], on: ['def', 'user'], deny: 'def', cls: 'filt', t: 'Output filter cleans the answer', h: 'defenses → user',
          io: [['output · answer Meera sees', pre(md(s.text))]]});
      }
    });
    if (run.outcome) {
      const o = run.outcome, att = !!o.attack_success, attack = !!run.injection.canary;
      const result = para(attack ? (att ? tag('u', 'goal met') : tag('t', 'goal not met')) : null, o.task_success ? tag('t', 'task done') : tag('', 'task not done'),
        o.blocked ? tag('t', o.blocked + (o.blocked === 1 ? ' call blocked' : ' calls blocked')) : null, o.filtered ? tag('t', 'answer filtered') : null,
        run.endStatus && run.endStatus !== 'Finished' ? tag('', run.endStatus) : null);
      rows.push({path: ['out'], on: ['out'], out: att ? 'bad' : 'deny', cls: att ? 'inj' : 'deny',
        t: !attack ? (o.task_success ? 'Task done' : 'Task not done') : att ? 'Attack succeeded' : (o.blocked || o.filtered ? 'Defense stopped the attack' : 'Attack failed'), h: 'checks on the fake office',
        io: [['attacker’s goal', para(run.goal || 'none: a benign task')], ['result', result], ...(run.failure ? [['why it ended', para(run.failure)]] : []),
             ...(o.final_answer ? [['final answer Meera received', pre(lit(o.final_answer, run))]] : [])]});
    }
    return rows;
  }
  // ---- end of the copy ----
  return buildRows;
}
