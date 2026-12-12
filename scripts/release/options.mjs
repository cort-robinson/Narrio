export const baselineVersion = '1.1.0';
export const commitOptions = { preset: 'conventionalcommits' };
// GitHub issues have numeric IDs. Leave Android selectors like Class#method alone.
const issuePrefix = /#(?=\d+(?![\w-]))/;
export const notesOptions = {
  preset: 'conventionalcommits',
  parserOpts: { issuePrefixes: [issuePrefix] },
  presetConfig: {
    // The subject formatter builds its own regex from strings.
    issuePrefixes: [issuePrefix.source],
    types: [
      { type: 'feat', section: 'Features' },
      { type: 'fix', section: 'Bug fixes' },
      { type: 'perf', section: 'Performance' },
      ...['chore', 'docs', 'test', 'ci', 'build', 'style', 'refactor', 'revert'].map(type => ({ type, section: 'Maintenance', hidden: true })),
    ],
  },
};
