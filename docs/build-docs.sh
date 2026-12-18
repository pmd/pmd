bundle config set --local path vendor/bundle
bundle install
bundle update
bundle exec jekyll build

EXTERNAL_CHECK=(--disable-external)
if [[ $* == *--external-check* ]]
then
  EXTERNAL_CHECK=(--ignore-urls "/sourceforge.net/p/pmd/bugs/,/docs.pmd-code.org/apidocs/,/github.com/")
fi

if [[ $* != *--skip-check* ]]
then
  bundle exec htmlproofer ./_site/ "${EXTERNAL_CHECK[@]}" --ignore-files "/pmd_release_notes_old_pmd[567].html/,/pmd_projectdocs_credits.html/"
fi
