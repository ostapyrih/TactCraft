(function () {
  try { localStorage.setItem('lang', document.documentElement.lang); } catch (e) { /* private window */ }
  var menu = document.getElementById('menu'), nav = document.getElementById('nav');
  menu.addEventListener('click', function () {
    menu.setAttribute('aria-expanded', String(nav.classList.toggle('open')));
  });
  // Wide tables scroll by themselves on a telephone.
  document.querySelectorAll('main table').forEach(function (table) {
    var box = document.createElement('div');
    box.className = 'wide';
    table.replaceWith(box);
    box.append(table);
  });

  var input = document.getElementById('search'), found = document.getElementById('found'), entries = null;
  function plain(text) { return text.toLowerCase().replace(/[’ʼ`]/g, "'"); }
  // The index holds the pages as they are written: put the names in place of the tags for items.
  function tidy(list) {
    var names = {};
    list = list.filter(Boolean);
    list.forEach(function (entry) { if (entry.i) { names[entry.u.split('#')[1]] = entry.t; } });
    list.forEach(function (entry) {
      entry.x = entry.x.replace(/\{%.*?%\}/g, function (tag) {
        var text = /text=["“”«]([^"“”»]+)/.exec(tag), id = /id=["“”«](\w+)/.exec(tag);
        return text ? text[1] : id && names[id[1]] || '';
      }).replace(/\s+/g, ' ');
    });
    return list;
  }
  function load() {
    if (!entries) {
      entries = fetch(document.body.dataset.search).then(function (r) { return r.json(); }).then(tidy);
    }
    return entries;
  }
  function show(list) {
    var words = plain(input.value).split(/\s+/).filter(Boolean);
    found.replaceChildren();
    found.hidden = !words.length;
    if (!words.length) { return; }
    var hits = list.map(function (entry) {
      var title = plain(entry.t), text = plain(entry.x);
      var score = words.reduce(function (sum, word) {
        return sum < 0 ? sum : title.includes(word) ? sum + 10 : text.includes(word) ? sum + 1 : -1;
      }, 0);
      return {entry: entry, score: score, at: text.indexOf(words[0])};
    }).filter(function (hit) { return hit.score > 0; }).sort(function (a, b) { return b.score - a.score; }).slice(0, 9);
    hits.forEach(function (hit) {
      var link = document.createElement('a'), note = document.createElement('small');
      link.href = hit.entry.u;
      if (hit.entry.i) {
        var icon = document.createElement('img');
        icon.src = hit.entry.i;
        icon.alt = '';
        link.append(icon);
      }
      link.append(hit.entry.t);
      note.textContent = hit.at < 0 || hit.entry.i ? hit.entry.x.slice(0, 90) : hit.entry.x.slice(hit.entry.x.lastIndexOf(' ', Math.max(0, hit.at - 30)) + 1, hit.at + 70).replace(/ \S*$/, '…');
      link.append(note);
      found.append(link);
    });
    if (!hits.length) { found.textContent = document.body.dataset.nothing; }
  }
  input.addEventListener('focus', load);
  input.addEventListener('input', function () { load().then(show); });
  input.addEventListener('keydown', function (event) {
    if (event.key === 'Enter' && found.querySelector('a')) { found.querySelector('a').click(); }
    if (event.key === 'Escape') { input.value = ''; found.hidden = true; }
  });
  document.addEventListener('click', function (event) {
    if (!event.target.closest('.search') || event.target.closest('#found a')) { found.hidden = true; }
  });
})();
