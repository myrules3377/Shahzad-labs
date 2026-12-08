/**
 * Curated student-first public learning sources.
 * Domains point to official documentation, universities, standards bodies,
 * or open educational repositories. Search stays a single upstream request
 * so adding more source coverage does not multiply chat latency.
 */
export const STUDENT_SOURCE_CATALOG = Object.freeze({
  programming: [
    "docs.python.org", "developer.mozilla.org", "docs.github.com",
    "git-scm.com", "freecodecamp.org", "ocw.mit.edu",
    "cs50.harvard.edu", "open.umn.edu"
  ],
  cybersecurity: [
    "owasp.org", "cisa.gov", "nist.gov", "csrc.nist.gov",
    "skillsbuild.org", "netacad.com", "learn.microsoft.com",
    "cloudflare.com"
  ],
  networking: [
    "netacad.com", "rfc-editor.org", "cloudflare.com",
    "wireshark.org", "learn.microsoft.com", "docs.fedoraproject.org",
    "cisco.com", "open.umn.edu"
  ],
  ai_data: [
    "huggingface.co", "pytorch.org", "tensorflow.org",
    "scikit-learn.org", "pandas.pydata.org", "kaggle.com",
    "ocw.mit.edu", "openstax.org"
  ],
  books_courses: [
    "openstax.org", "open.umn.edu", "uotinitiative.org",
    "freetechbooks.org", "ocw.mit.edu", "collection.bccampus.ca",
    "doabooks.org", "oapen.org"
  ],
  general_student: [
    "khanacademy.org", "openstax.org", "ocw.mit.edu",
    "open.umn.edu", "freecodecamp.org", "skillsbuild.org",
    "learn.microsoft.com", "developer.mozilla.org"
  ]
});

const TOPIC_PATTERNS = [
  ["cybersecurity", /\b(cyber ?security|information security|application security|secure coding|owasp|digital safety|defensive security)\b/i],
  ["networking", /\b(networking|computer networks|tcp\/?ip|dns|routing|switching|wireshark|network security)\b/i],
  ["ai_data", /\b(artificial intelligence|machine learning|deep learning|data science|data analysis|neural network|pytorch|tensorflow|llm)\b/i],
  ["programming", /\b(programming|coding|python|java|javascript|typescript|dart|flutter|kotlin|c\+\+|html|css|git|linux|database|sql|software development|computer science)\b/i],
  ["books_courses", /\b(books?|textbooks?|ebooks?|open access|course materials|study resources|learning resources|tutorials?|courses?|lecture notes|documentation|syllabus)\b/i]
];

export function classifyStudentResearchTopic(query) {
  const value = String(query || "");
  for (const [category, pattern] of TOPIC_PATTERNS) {
    if (pattern.test(value)) return category;
  }
  if (/\\b(student|school|exam|homework|biology|mathematics|math|chemistry|physics|science|study)\\b/i.test(value)) return "general_student";\n  return "general";
}

export function buildStudentSearchQuery(query) {
  const category = classifyStudentResearchTopic(query);
  const domains = STUDENT_SOURCE_CATALOG[category] || [];
  const siteFilter = domains.map(domain => `site:${domain}`).join(" OR ");
  return {
    category,
    domains,
    query: `${String(query || "").trim()} (${siteFilter})`.slice(0, 500)
  };
}

export function isCatalogSource(url, domains) {
  try {
    const host = new URL(url).hostname.toLowerCase();
    return (domains || []).some(domain => host === domain || host.endsWith(`.${domain}`));
  } catch {
    return false;
  }
}
