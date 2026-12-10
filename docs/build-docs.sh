bundle config set --local path vendor/bundle
bundle install
bundle update
bundle exec jekyll build
bundle exec htmlproofer ./_site/ --disable-external --no-enforce-https --ignore-files "/pmd_release_notes_old_pmd[567].html/,/pmd_projectdocs_credits.html/"
