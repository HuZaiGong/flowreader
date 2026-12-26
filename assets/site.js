(() => {
  'use strict';

  const STRINGS = {
    zh: {
      htmlLang: 'zh-CN',
      title: 'FlowReader 心流阅读 — 离线优先的 Android 电子书阅读器',
      desc: 'FlowReader 心流阅读是一款离线优先的 Android 电子书阅读器：没有账号、云同步或遥测，18 套阅读色板、FTS4 中文全文搜索与 9 种界面语言，全部在本机完成。下载 v56.8 APK。',
      ogTitle: 'FlowReader 心流阅读 — 离线优先的 Android 电子书阅读器',
      ogDesc: '没有账号，没有云同步，没有遥测。18 套 WCAG AA 阅读色板、FTS4 中文全文搜索、9 种界面语言。GPL-3.0 开源。',
      langSwitchAria: '切换为英文',
      langButton: 'EN',
      menuOpen: '打开导航菜单',
      menuClose: '关闭导航菜单',
      dotLabel: (name) => `在演示中试用${name}`,
      highlightStatus: (name) => `已应用${name}高亮。`,
      copiedSelection: '已复制所选文字。',
      copyFailed: '复制失败，请手动选择文字。',
      bookmarkOn: '已为所选文字加书签。',
      bookmarkOff: '已移除书签。',
      bookmarkLabelOn: '已加书签',
      bookmarkLabelOff: '加书签',
      mode: {
        SLIDE: '章节内保持滚动；切章时以滚动动画落到新章节的位置。',
        PAGED: '按实测内容分页显示。点击或滑过末页进入下一章，点击或滑过首页回到上一章；首尾无相邻章节时不会产生无效翻页。',
        NONE: '不播放翻页动画，点击或滑动后直接落到目标位置。',
      },
      search: {
        promptSummary: '输入中文词、单字或中英混排查询。',
        promptBox: '输入关键词开始搜索。',
        foldedSummary: '折叠后没有字母或数字，无法查询。',
        foldedBox: '标点与空白不会进入索引查询。',
        gateSummary: 'isSearchableQuery() 拒绝单个拉丁字母或数字：范围过宽。',
        gateBox: '试试两个以上字符，或单个汉字。',
        matchSummary: (count) => `命中 ${count} 个示例章节 · FTS4 短语匹配`,
        noSummary: '0 个示例章节命中 · FTS4 短语匹配',
        noResults: (query) => `示例索引里没有与「${query}」匹配的短语。`,
        bodyLabel: '正文命中',
        singleToken: '—（单字前缀）',
      },
      shaCopied: '已复制 APK 的 SHA-256。',
      shaFailed: '复制失败，请手动选择摘要。',
    },
    en: {
      htmlLang: 'en',
      title: 'FlowReader — Offline-first Android ebook reader',
      desc: 'FlowReader is an offline-first Android ebook reader: no account, cloud sync or telemetry. 18 WCAG AA reading palettes, FTS4 Chinese full-text search and 9 interface languages, all on device. Download v56.8 APK.',
      ogTitle: 'FlowReader — Offline-first Android ebook reader',
      ogDesc: 'No account, no cloud sync, no telemetry. 18 WCAG AA reading palettes, FTS4 Chinese full-text search and 9 interface languages. GPL-3.0 source.',
      langSwitchAria: 'Switch to Chinese',
      langButton: '中文',
      menuOpen: 'Open navigation menu',
      menuClose: 'Close navigation menu',
      dotLabel: (name) => `Try ${name} in the reader demo`,
      highlightStatus: (name) => `${name} highlight applied.`,
      copiedSelection: 'Selected text copied.',
      copyFailed: 'Copy failed. Please select the text manually.',
      bookmarkOn: 'Bookmark added for the selected text.',
      bookmarkOff: 'Bookmark removed.',
      bookmarkLabelOn: 'Bookmarked',
      bookmarkLabelOff: 'Add bookmark',
      mode: {
        SLIDE: 'Scrolls within a chapter; changing chapter lands on the new chapter with a scroll animation.',
        PAGED: 'Paginates measured content. Tap or swipe past the last page for the next chapter, or before the first page for the previous one; no empty turn occurs at either end of the book.',
        NONE: 'No page-turn animation: tapping or swiping lands directly at the target position.',
      },
      search: {
        promptSummary: 'Enter a Chinese word, a single character, or a mixed-script query.',
        promptBox: 'Type a query to start searching.',
        foldedSummary: 'Nothing foldable remains — no letters or digits to search.',
        foldedBox: 'Punctuation and whitespace never enter the index query.',
        gateSummary: 'isSearchableQuery() rejects a single Latin letter or digit as too broad.',
        gateBox: 'Try two or more characters, or one Chinese character.',
        matchSummary: (count) => `${count} sample ${count === 1 ? 'chapter' : 'chapters'} matched · FTS4 phrase match`,
        noSummary: '0 sample chapters matched · FTS4 phrase match',
        noResults: (query) => `The sample index has no phrase matching “${query}”.`,
        bodyLabel: 'Phrase match in text',
        singleToken: '— (single-char prefix)',
      },
      shaCopied: 'APK SHA-256 copied.',
      shaFailed: 'Copy failed. Please select the digest manually.',
    },
  };

  const SEARCH_SAMPLES = [
    {
      bookZh: '心流',
      bookEn: 'Flow',
      titleZh: '第二章 · 注意力的入口',
      titleEn: 'Ch. 2 · The doorway of attention',
      body: '这是一个关于心流阅读的故事。江南的雨落在青石板上，上海海上却起了风。爱读书的人，总会在句子里停一停。Flow 与心流，在这里相遇。',
    },
    {
      bookZh: '江南',
      bookEn: 'Jiangnan',
      titleZh: '第三章 · 石桥与潮声',
      titleEn: 'Ch. 3 · Stone bridge, tide sound',
      body: '船从上海出发，想起江南的石桥，也想起海上上海的小城。心流不只在书页里，也在每一次专注的呼吸之间。爱读故事的人，总会记得回家的路。',
    },
  ];

  const state = {
    lang: 'zh',
    palette: 'SEPIA',
    fontSize: 20,
    lineHeightTenths: 18,
    selColor: '#FFFF00',
    selColorZh: '黄色',
    selColorEn: 'Yellow',
    selStatus: null,
    bookmarked: false,
    mode: 'SLIDE',
    searchQuery: '心流',
    shaStatus: null,
  };

  const FOLD_CHAR = /[\p{L}\p{Nd}]/u;

  function foldWithMap(text) {
    const chars = [];
    const map = [];
    let i = 0;
    while (i < text.length) {
      const cp = text.codePointAt(i);
      const ch = String.fromCodePoint(cp);
      const size = ch.length;
      if (FOLD_CHAR.test(ch)) {
        const lowered = ch.toLowerCase();
        for (const lc of lowered) {
          chars.push(lc);
          map.push({ start: i, end: i + size });
        }
      }
      i += size;
    }
    return { chars, map };
  }

  function tokensOf(chars) {
    if (chars.length === 0) return [];
    if (chars.length === 1) return [{ text: chars[0], start: 0 }];
    const tokens = [];
    for (let i = 0; i < chars.length - 1; i += 1) {
      tokens.push({ text: chars[i] + chars[i + 1], start: i });
    }
    return tokens;
  }

  function isSearchable(chars) {
    if (chars.length === 0) return false;
    if (chars.length > 1) return true;
    return chars[0].codePointAt(0) > 0x7f;
  }

  function matchExpression(chars) {
    if (chars.length === 0) return null;
    if (chars.length === 1) return `"${chars[0]}*"`;
    return `"${tokensOf(chars).map((token) => token.text).join(' ')}"`;
  }

  function mergeRanges(ranges) {
    if (ranges.length === 0) return [];
    const sorted = ranges
      .slice()
      .sort((a, b) => a.start - b.start || a.end - b.end);
    const merged = [sorted[0]];
    for (let i = 1; i < sorted.length; i += 1) {
      const current = sorted[i];
      const last = merged[merged.length - 1];
      if (current.start <= last.end) {
        last.end = Math.max(last.end, current.end);
      } else {
        merged.push({ start: current.start, end: current.end });
      }
    }
    return merged;
  }

  function findRanges(text, queryChars) {
    if (queryChars.length === 0) return [];
    const doc = foldWithMap(text);
    const docTokens = tokensOf(doc.chars);
    const ranges = [];

    if (queryChars.length === 1) {
      const needle = queryChars[0];
      for (const token of docTokens) {
        if (token.text === needle || token.text.startsWith(needle)) {
          const mapped = doc.map[token.start];
          if (mapped) ranges.push({ start: mapped.start, end: mapped.end });
        }
      }
      return mergeRanges(ranges);
    }

    const queryTokens = tokensOf(queryChars).map((token) => token.text);
    const width = queryTokens.length;
    for (let i = 0; i + width <= docTokens.length; i += 1) {
      let matched = true;
      for (let j = 0; j < width; j += 1) {
        if (docTokens[i + j].text !== queryTokens[j]) {
          matched = false;
          break;
        }
      }
      if (!matched) continue;
      const firstFolded = docTokens[i].start;
      const lastFolded = docTokens[i + width - 1].start + 1;
      const first = doc.map[firstFolded];
      const last = doc.map[lastFolded];
      if (first && last) ranges.push({ start: first.start, end: last.end });
    }
    return mergeRanges(ranges);
  }

  function highlightedFragment(text, ranges) {
    const fragment = document.createDocumentFragment();
    let cursor = 0;
    for (const range of ranges) {
      const start = Math.max(cursor, Math.min(range.start, text.length));
      const end = Math.max(start, Math.min(range.end, text.length));
      if (start > cursor) fragment.appendChild(document.createTextNode(text.slice(cursor, start)));
      if (end > start) {
        const mark = document.createElement('mark');
        mark.textContent = text.slice(start, end);
        fragment.appendChild(mark);
      }
      cursor = Math.max(cursor, end);
    }
    if (cursor < text.length) fragment.appendChild(document.createTextNode(text.slice(cursor)));
    return fragment;
  }

  function node(id) {
    return document.getElementById(id);
  }

  function readStoredLang() {
    try {
      return localStorage.getItem('fr-lang') === 'en' ? 'en' : 'zh';
    } catch (error) {
      return 'zh';
    }
  }

  function storeLang(lang) {
    try {
      localStorage.setItem('fr-lang', lang);
    } catch (error) {
      /* Storage can be unavailable in private modes; switching still works. */
    }
  }

  function init() {
    const els = {
      langBtn: node('langBtn'),
      menuToggle: node('menuToggle'),
      mobileMenu: node('mobileMenu'),
      readerDemo: node('readerDemo'),
      fontRange: node('fontRange'),
      fontOut: node('fontOut'),
      lineRange: node('lineRange'),
      lineOut: node('lineOut'),
      heroPaletteDots: node('heroPaletteDots'),
      heroPaletteName: node('heroPaletteName'),
      paletteCurrent: node('paletteCurrent'),
      paletteRatio: node('paletteRatio'),
      selectionStatus: node('selectionStatus'),
      copySelection: node('copySelection'),
      bookmarkSelection: node('bookmarkSelection'),
      bookmarkLabel: node('bookmarkLabel'),
      modeDesc: node('modeDesc'),
      searchInput: node('searchInput'),
      searchSummary: node('searchSummary'),
      searchResults: node('searchResults'),
      tokenExpr: node('tokenExpr'),
      tokenIndexed: node('tokenIndexed'),
      copySha: node('copySha'),
      copyStatus: node('copyStatus'),
    };

    const paletteCards = Array.from(document.querySelectorAll('.palette-card'));
    const palettes = paletteCards.map((card) => {
      const ratio = card.querySelector('.palette-ratio');
      return {
        key: card.dataset.palette,
        bg: card.style.getPropertyValue('--p-bg').trim(),
        fg: card.style.getPropertyValue('--p-fg').trim(),
        muted: card.style.getPropertyValue('--p-mu').trim(),
        nameZh: card.dataset.nameZh,
        nameEn: card.dataset.nameEn,
        ratio: ratio ? ratio.textContent.trim() : '',
        card,
      };
    });

    const paletteDots = [];
    els.heroPaletteDots.replaceChildren();
    palettes.forEach((palette) => {
      const dot = document.createElement('button');
      dot.type = 'button';
      dot.className = 'palette-dot';
      dot.style.setProperty('--sw', palette.bg);
      dot.setAttribute('aria-pressed', 'false');
      const swatch = document.createElement('i');
      swatch.setAttribute('aria-hidden', 'true');
      dot.appendChild(swatch);
      dot.addEventListener('click', () => setPalette(palette.key));
      paletteDots.push({ button: dot, palette });
      els.heroPaletteDots.appendChild(dot);
    });

    const colorDots = Array.from(document.querySelectorAll('.color-dot'));
    const modeButtons = Array.from(document.querySelectorAll('.segmented [data-mode]'));
    const searchChips = Array.from(document.querySelectorAll('.search-chip'));
    const staticNodes = Array.from(document.querySelectorAll('[data-en]'));
    const htmlNodes = Array.from(document.querySelectorAll('[data-en-html]'));
    const placeholderNodes = Array.from(document.querySelectorAll('[data-en-placeholder]'));
    const ariaNodes = Array.from(document.querySelectorAll('[data-en-aria-label]'));

    const originalText = new Map();
    const originalHtml = new Map();
    const originalPlaceholder = new Map();
    const originalAria = new Map();
    staticNodes.forEach((el) => originalText.set(el, el.innerHTML));
    htmlNodes.forEach((el) => originalHtml.set(el, el.innerHTML));
    placeholderNodes.forEach((el) => originalPlaceholder.set(el, el.getAttribute('placeholder') || ''));
    ariaNodes.forEach((el, index) => originalAria.set(el, el.getAttribute('aria-label') || `aria-${index}`));

    function t() {
      return STRINGS[state.lang];
    }

    function paletteFor(key) {
      return palettes.find((palette) => palette.key === key) || palettes[1] || palettes[0];
    }

    function paletteName(palette) {
      return state.lang === 'en' ? palette.nameEn : palette.nameZh;
    }

    function selectedColorName() {
      return state.lang === 'en' ? state.selColorEn : state.selColorZh;
    }

    function syncPalette() {
      const palette = paletteFor(state.palette);
      if (!palette) return;
      els.readerDemo.style.setProperty('--r-bg', palette.bg);
      els.readerDemo.style.setProperty('--r-fg', palette.fg);
      els.readerDemo.style.setProperty('--r-mu', palette.muted);
      els.heroPaletteName.textContent = paletteName(palette);
      els.paletteCurrent.textContent = paletteName(palette);
      els.paletteRatio.textContent = palette.ratio;
      paletteCards.forEach((card) => {
        card.setAttribute('aria-pressed', String(card.dataset.palette === palette.key));
      });
      paletteDots.forEach(({ button, palette: dotPalette }) => {
        const pressed = dotPalette.key === palette.key;
        button.setAttribute('aria-pressed', String(pressed));
        button.setAttribute('aria-label', t().dotLabel(paletteName(dotPalette)));
      });
    }

    function setPalette(key) {
      state.palette = key;
      syncPalette();
    }

    function syncRange() {
      els.readerDemo.style.setProperty('--r-size', `${state.fontSize}px`);
      els.readerDemo.style.setProperty('--r-lh', (state.lineHeightTenths / 10).toFixed(1));
      els.fontOut.textContent = `${state.fontSize}sp`;
      els.lineOut.textContent = `${(state.lineHeightTenths / 10).toFixed(1)}×`;
    }

    function renderSelectionStatus() {
      if (!state.selStatus) {
        els.selectionStatus.textContent = '';
        return;
      }
      const strings = t();
      switch (state.selStatus.type) {
        case 'highlight':
          els.selectionStatus.textContent = strings.highlightStatus(selectedColorName());
          break;
        case 'copy-ok':
          els.selectionStatus.textContent = strings.copiedSelection;
          break;
        case 'copy-fail':
          els.selectionStatus.textContent = strings.copyFailed;
          break;
        case 'bookmark-on':
          els.selectionStatus.textContent = strings.bookmarkOn;
          break;
        case 'bookmark-off':
          els.selectionStatus.textContent = strings.bookmarkOff;
          break;
        default:
          els.selectionStatus.textContent = '';
      }
    }

    function syncSelection() {
      const mark = node('selMark');
      if (mark) mark.style.backgroundColor = state.selColor;
      colorDots.forEach((dot) => {
        dot.setAttribute('aria-pressed', String(dot.dataset.color.toUpperCase() === state.selColor.toUpperCase()));
      });
      els.bookmarkSelection.setAttribute('aria-pressed', String(state.bookmarked));
      els.bookmarkLabel.textContent = state.bookmarked ? t().bookmarkLabelOn : t().bookmarkLabelOff;
      renderSelectionStatus();
    }

    function syncMode() {
      modeButtons.forEach((button) => {
        button.setAttribute('aria-checked', String(button.dataset.mode === state.mode));
      });
      els.modeDesc.textContent = t().mode[state.mode] || '';
    }

    function selectMode(mode) {
      if (!Object.prototype.hasOwnProperty.call(t().mode, mode)) return;
      state.mode = mode;
      syncMode();
    }

    function renderSearch() {
      const strings = t().search;
      const query = els.searchInput.value;
      els.searchInput.value = query;
      const queryFold = foldWithMap(query);
      const queryChars = queryFold.chars;
      const folded = queryChars.join('');
      const expr = matchExpression(queryChars);

      els.tokenExpr.textContent = expr || '—';
      if (!folded) {
        els.tokenIndexed.textContent = '—';
      } else if (queryChars.length === 1) {
        els.tokenIndexed.textContent = strings.singleToken;
      } else {
        els.tokenIndexed.textContent = tokensOf(queryChars).map((token) => token.text).join(' ');
      }

      const results = [];
      if (folded && isSearchable(queryChars)) {
        SEARCH_SAMPLES.forEach((sample) => {
          const ranges = findRanges(sample.body, queryChars);
          if (ranges.length > 0) results.push({ sample, ranges });
        });
      }

      const children = [];
      if (!folded) {
        els.searchSummary.textContent = query.trim().length > 0 ? strings.foldedSummary : strings.promptSummary;
        const empty = document.createElement('div');
        empty.className = 'result-empty';
        empty.textContent = query.trim().length > 0 ? strings.foldedBox : strings.promptBox;
        children.push(empty);
      } else if (!isSearchable(queryChars)) {
        els.searchSummary.textContent = strings.gateSummary;
        const empty = document.createElement('div');
        empty.className = 'result-empty';
        empty.textContent = strings.gateBox;
        children.push(empty);
      } else if (results.length === 0) {
        els.searchSummary.textContent = strings.noSummary;
        const empty = document.createElement('div');
        empty.className = 'result-empty';
        empty.textContent = strings.noResults(query);
        children.push(empty);
      } else {
        els.searchSummary.textContent = strings.matchSummary(results.length);
        results.forEach(({ sample, ranges }) => {
          const card = document.createElement('article');
          card.className = 'result-card';
          const meta = document.createElement('div');
          meta.className = 'result-meta';
          const source = document.createElement('span');
          const bookName = state.lang === 'en' ? sample.bookEn : sample.bookZh;
          const chapterTitle = state.lang === 'en' ? sample.titleEn : sample.titleZh;
          source.textContent = `${bookName} · ${chapterTitle}`;
          const kind = document.createElement('span');
          kind.textContent = strings.bodyLabel;
          meta.append(source, kind);
          const text = document.createElement('p');
          text.className = 'result-text';
          text.appendChild(highlightedFragment(sample.body, ranges));
          card.append(meta, text);
          children.push(card);
        });
      }
      els.searchResults.replaceChildren(...children);
    }

    function renderShaStatus() {
      if (!state.shaStatus) {
        els.copyStatus.textContent = '';
        return;
      }
      els.copyStatus.textContent = state.shaStatus === 'ok' ? t().shaCopied : t().shaFailed;
    }

    function menuIsOpen() {
      return els.mobileMenu.classList.contains('is-open');
    }

    function syncMenuLabel() {
      const strings = t();
      els.menuToggle.setAttribute('aria-label', menuIsOpen() ? strings.menuClose : strings.menuOpen);
    }

    function setMenu(open) {
      els.mobileMenu.classList.toggle('is-open', open);
      els.menuToggle.setAttribute('aria-expanded', String(open));
      syncMenuLabel();
    }

    function applyLanguage(lang) {
      state.lang = lang === 'en' ? 'en' : 'zh';
      const strings = t();
      const isEnglish = state.lang === 'en';

      document.documentElement.lang = strings.htmlLang;
      document.title = strings.title;
      node('metaDescription').setAttribute('content', strings.desc);
      node('ogTitle').setAttribute('content', strings.ogTitle);
      node('ogDescription').setAttribute('content', strings.ogDesc);

      staticNodes.forEach((el) => {
        if (isEnglish) el.textContent = el.dataset.en || '';
        else el.innerHTML = originalText.get(el);
      });
      htmlNodes.forEach((el) => {
        if (isEnglish) el.innerHTML = el.dataset.enHtml || '';
        else el.innerHTML = originalHtml.get(el);
      });
      placeholderNodes.forEach((el) => {
        if (isEnglish) el.setAttribute('placeholder', el.dataset.enPlaceholder || '');
        else el.setAttribute('placeholder', originalPlaceholder.get(el) || '');
      });
      ariaNodes.forEach((el) => {
        if (isEnglish) el.setAttribute('aria-label', el.dataset.enAriaLabel || '');
        else el.setAttribute('aria-label', originalAria.get(el) || '');
      });

      els.langBtn.textContent = strings.langButton;
      els.langBtn.setAttribute('aria-label', strings.langSwitchAria);
      document.body.classList.toggle('lang-en', isEnglish);

      syncMenuLabel();
      syncPalette();
      syncRange();
      syncSelection();
      syncMode();
      renderSearch();
      renderShaStatus();
    }

    async function copyText(text) {
      try {
        if (navigator.clipboard && window.isSecureContext) {
          await navigator.clipboard.writeText(text);
          return true;
        }
      } catch (error) {
        /* Fall through to the selection-based copy path. */
      }
      try {
        const area = document.createElement('textarea');
        area.value = text;
        area.setAttribute('readonly', '');
        area.style.position = 'fixed';
        area.style.top = '0';
        area.style.left = '-9999px';
        area.style.opacity = '0';
        document.body.appendChild(area);
        area.focus();
        area.select();
        const ok = document.execCommand('copy');
        area.remove();
        return ok;
      } catch (error) {
        return false;
      }
    }

    els.langBtn.addEventListener('click', () => {
      const next = state.lang === 'zh' ? 'en' : 'zh';
      storeLang(next);
      applyLanguage(next);
    });

    els.menuToggle.addEventListener('click', () => {
      setMenu(!menuIsOpen());
    });
    els.mobileMenu.querySelectorAll('a').forEach((link) => {
      link.addEventListener('click', () => setMenu(false));
    });
    document.addEventListener('keydown', (event) => {
      if (event.key === 'Escape' && menuIsOpen()) {
        setMenu(false);
        els.menuToggle.focus();
      }
    });
    window.addEventListener('resize', () => {
      if (window.innerWidth > 960 && menuIsOpen()) setMenu(false);
    });

    paletteCards.forEach((card) => {
      card.addEventListener('click', () => setPalette(card.dataset.palette));
    });

    const demoControls = document.querySelector('.demo-controls');
    if (demoControls) {
      demoControls.addEventListener('submit', (event) => event.preventDefault());
    }

    els.fontRange.addEventListener('input', () => {
      state.fontSize = Number(els.fontRange.value);
      syncRange();
    });
    els.lineRange.addEventListener('input', () => {
      state.lineHeightTenths = Number(els.lineRange.value);
      syncRange();
    });

    colorDots.forEach((dot) => {
      dot.addEventListener('click', () => {
        state.selColor = dot.dataset.color;
        state.selColorZh = dot.dataset.nameZh;
        state.selColorEn = dot.dataset.nameEn;
        state.selStatus = { type: 'highlight' };
        syncSelection();
      });
    });

    els.copySelection.addEventListener('click', async () => {
      const mark = node('selMark');
      const ok = await copyText(mark ? mark.textContent : '');
      state.selStatus = { type: ok ? 'copy-ok' : 'copy-fail' };
      renderSelectionStatus();
    });

    els.bookmarkSelection.addEventListener('click', () => {
      state.bookmarked = !state.bookmarked;
      state.selStatus = { type: state.bookmarked ? 'bookmark-on' : 'bookmark-off' };
      syncSelection();
    });

    modeButtons.forEach((button, index) => {
      button.addEventListener('click', () => selectMode(button.dataset.mode));
      button.addEventListener('keydown', (event) => {
        let nextIndex = null;
        if (event.key === 'ArrowRight' || event.key === 'ArrowDown') nextIndex = (index + 1) % modeButtons.length;
        if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') nextIndex = (index - 1 + modeButtons.length) % modeButtons.length;
        if (nextIndex === null) return;
        event.preventDefault();
        const next = modeButtons[nextIndex];
        selectMode(next.dataset.mode);
        next.focus();
      });
    });

    els.searchInput.addEventListener('input', renderSearch);
    searchChips.forEach((chip) => {
      chip.addEventListener('click', () => {
        els.searchInput.value = chip.dataset.query || '';
        renderSearch();
        els.searchInput.focus();
      });
    });

    els.copySha.addEventListener('click', async () => {
      const ok = await copyText(node('shaValue').textContent.trim());
      state.shaStatus = ok ? 'ok' : 'fail';
      renderShaStatus();
    });

    state.lang = readStoredLang();
    applyLanguage(state.lang);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init, { once: true });
  } else {
    init();
  }
})();
