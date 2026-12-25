#!/usr/bin/env ruby

# Generates release_notes.md from GitHub milestone and issues
# Migrated from .ci/tools/release-notes-generate.sh
# 
# Usage:
#   ruby generate_release_notes.rb <last_version> <new_version>
# 
# Environment:
#   GITHUB_TOKEN (optional) - for authenticated API requests

require 'yaml'
require 'date'
require 'net/http'
require 'json'

# Configuration
REPO = 'pmd/pmd'
GITHUB_API_BASE = 'https://api.github.com'

class ReleaseNotesGenerator
  def initialize(docs_dir, last_version, release_version)
    @docs_dir = docs_dir
    @last_version = last_version
    @release_version = release_version
    @config = load_config
    @token = ENV['GITHUB_TOKEN']
  end

  def load_config
    config_file = File.join(@docs_dir, '_config.yml')
    unless File.exist?(config_file)
      puts "ERROR: #{config_file} not found"
      exit 1
    end
    # Ruby 3.1+ requires permitted_classes for Date/Time objects in YAML
    YAML.load_file(config_file, permitted_classes: [Date, Time, Symbol])
  end

  def fetch_milestone
    url = "#{GITHUB_API_BASE}/repos/#{REPO}/milestones"
    response = make_request(url, { state: 'all', direction: 'desc', per_page: 10, page: 1 })
    
    milestone = response.find { |m| m['title'] == @release_version }
    unless milestone
      puts "ERROR: Milestone '#{@release_version}' not found"
      exit 1
    end
    
    milestone
  end

  def fetch_issues_for_milestone(milestone_number)
    issues = []
    page = 1
    
    loop do
      url = "#{GITHUB_API_BASE}/repos/#{REPO}/issues"
      response = make_request(url, { 
        milestone: milestone_number, 
        state: 'closed',
        sort: 'created',
        order: 'asc',
        page: page,
        per_page: 30
      })
      
      break if response.empty?
      issues.concat(response)
      page += 1
      
      # Stop after 10 pages
      if page > 10
        puts ""
        puts "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!"
        puts "!!!!!!!!!!!!!! reached page 10, stopping now !!!!!!!!!!!!!"
        puts "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!"
        puts ""
        break
      end
    end
    
    issues
  end

  def make_request(url, params = {})
    uri = URI(url)
    uri.query = URI.encode_www_form(params) if params.any?
    
    http = Net::HTTP.new(uri.host, uri.port)
    http.use_ssl = true
    
    request = Net::HTTP::Get.new(uri)
    request['Authorization'] = "token #{@token}" if @token
    request['Accept'] = 'application/vnd.github.v3+json'
    request['X-GitHub-Api-Version'] = '2022-11-28'
    
    response = http.request(request)
    
    unless response.is_a?(Net::HTTPSuccess)
      puts "ERROR: GitHub API request failed: #{response.code} #{response.message}"
      puts response.body
      exit 1
    end
    
    JSON.parse(response.body)
  end

  def fetch_user_info_batch(logins)
    # Fetch user information for multiple logins using GraphQL
    # Returns a hash of login => name
    return {} if logins.empty?
    
    # GraphQL has query size limits, so batch in chunks of 50
    batch_size = 50
    users_by_login = {}
    
    logins.each_slice(batch_size) do |batch|
      query = build_graphql_query(batch)
      response = make_graphql_request(query)
      
      if response['data']
        response['data'].each do |_alias, user_data|
          if user_data
            login = user_data['login']
            name = user_data['name'] || login
            users_by_login[login] = name
          end
        end
      elsif response['errors']
        puts "WARNING: GraphQL errors: #{response['errors'].map { |e| e['message'] }.join(', ')}"
      end
    end
    
    users_by_login
  end

  def build_graphql_query(logins)
    # Build a GraphQL query with aliases for each login
    aliases = logins.map.with_index do |login, idx|
      "user#{idx}: user(login: \"#{login}\") { name login }"
    end.join("\n    ")
    
    %{
query {
    #{aliases}
}
    }.strip
  end

  def make_graphql_request(query)
    uri = URI("#{GITHUB_API_BASE}/graphql")
    
    http = Net::HTTP.new(uri.host, uri.port)
    http.use_ssl = true
    
    request = Net::HTTP::Post.new(uri)
    request['Authorization'] = "bearer #{@token}" if @token
    request['Content-Type'] = 'application/json'
    
    request.body = JSON.generate({ query: query })
    
    response = http.request(request)
    
    unless response.is_a?(Net::HTTPSuccess)
      puts "ERROR: GraphQL request failed: #{response.code} #{response.message}"
      puts response.body
      exit 1
    end
    
    JSON.parse(response.body)
  end

  def fetch_user_info(login)
    # Fallback for single user lookup (shouldn't be needed with batch approach)
    url = "#{GITHUB_API_BASE}/users/#{login}"
    user_json = make_request(url)
    user_json['name'] || login
  end

  def extract_language(title)
    # Extract language from [LANGUAGE] in title
    match = title.match(/\[([^\]]+)\]/)
    match ? match[1].strip : 'Other'
  end

  def build_fixed_issues_section(all_issues)
    fixed_issues = all_issues.reject { |issue| issue['pull_request'] }
    
    # Group by language
    grouped = {}
    fixed_issues.each do |issue|
      language = extract_language(issue['title'])
      grouped[language] ||= []
      grouped[language] << issue
    end
    
    # Sort languages alphabetically
    sorted_languages = grouped.keys.sort
    
    formatted_lines = []
    sorted_languages.each do |language|
      formatted_lines << "#### #{language}"
      formatted_lines << ""
      
      # Sort issues by number within each language group
      sorted_issues = grouped[language].sort_by { |issue| issue['number'] }
      sorted_issues.each do |issue|
        title = issue['title'].gsub('@', '@<!-- -->').gsub('[', '\\[')
        formatted_lines << "* [##{issue['number']}](https://github.com/#{REPO}/issues/#{issue['number']}): #{title}"
      end
      
      formatted_lines << ""
    end
    
    formatted = formatted_lines.join("\n").rstrip
    
    result = "### 🐛️ Fixed Issues\n<!-- content will be automatically generated, see /do-release.sh -->"
    result += "\n#{formatted}" unless formatted.empty?
    result
  end

  def build_merged_prs_section(all_issues)
    prs = all_issues.select { |issue| issue['pull_request'] }
                    .reject { |pr| pr['labels'].any? { |label| label['name'] == 'dependencies' } }
                    .sort_by { |pr| pr['number'] }
    
    # First pass: format all PRs
    formatted = prs.map do |pr|
      title = pr['title'].gsub('@', '@<!-- -->').gsub('[', '\\[')
      "* [##{pr['number']}](https://github.com/#{REPO}/pull/#{pr['number']}): #{title} - @#{pr['user']['login']}"
    end.join("\n")
    
    # Collect unique authors
    authors = prs.map { |pr| pr['user']['login'] }.uniq.sort
    
    # Resolve author names using GraphQL batch query
    if authors.any?
      puts "Resolving #{authors.length} author names in pull requests..."
      users_by_login = fetch_user_info_batch(authors)
      
      users_by_login.each do |login, user_name|
        search = " - @#{login}"
        replacement = " - [#{user_name}](https://github.com/#{login}) (@#{login})"
        formatted = formatted.gsub(search, replacement)
      end
    end
    
    result = "### ✨️ Merged pull requests\n<!-- content will be automatically generated, see /do-release.sh -->"
    result += "\n#{formatted}" unless formatted.empty?
    result
  end

  def build_dependency_updates_section(all_issues)
    dependency_prs = all_issues.select { |issue| issue['pull_request'] }
                               .select { |pr| pr['labels'].any? { |label| label['name'] == 'dependencies' } }
                               .sort_by { |pr| pr['number'] }
    
    if dependency_prs.empty?
      formatted = ""
    else
      formatted = dependency_prs.map do |pr|
        title = pr['title'].gsub('@', '@<!-- -->').gsub('[', '\\[')
        "* [##{pr['number']}](https://github.com/#{REPO}/pull/#{pr['number']}): #{title}"
      end.join("\n")
    end
    
    result = "### 📦️ Dependency updates\n<!-- content will be automatically generated, see /do-release.sh -->"
    result += "\n#{formatted}" unless formatted.empty?
    result
  end

  def build_stats_section(milestone_json, all_issues, dependency_prs_count)
    # Get commit count since last release
    begin
      tag = "pmd_releases/#{@last_version}"
      output = `git log #{tag}..HEAD --oneline --no-merges 2>/dev/null | wc -l`.strip
      commit_count = output.to_i
    rescue
      commit_count = 0
    end
    
    # Get timestamp of last release
    begin
      tag = "pmd_releases/#{@last_version}"
      output = `git log --max-count=1 --format="%at" #{tag} 2>/dev/null`.strip
      last_release_timestamp = output.to_i
      days_since_release = (Time.now.to_i - last_release_timestamp) / 86400
    rescue
      days_since_release = 0
    end
    
    closed_issues_count = milestone_json['closed_issues'] - dependency_prs_count
    
    "### 📈️ Stats\n<!-- content will be automatically generated, see /do-release.sh -->\n" +
    "* #{commit_count} commits\n" +
    "* #{closed_issues_count} closed tickets & PRs\n" +
    "* Days since last release: #{days_since_release}"
  end

  def insert(text, from_marker, end_marker, insertion)
    lines = text.split("\n")
    from_line = lines.find_index { |l| l.include?(from_marker) }
    end_line = lines.find_index { |l| l.include?(end_marker) }
    
    unless from_line && end_line
      puts "ERROR: Could not find markers in release notes"
      puts "  Looking for: '#{from_marker}' and '#{end_marker}'"
      exit 1
    end
    
    head = lines[0...from_line].join("\n")
    tail = lines[end_line..-1].join("\n")
    
    "#{head}\n#{insertion}\n\n#{tail}"
  end

  def run
    puts "Release version: #{@release_version}"
    puts "Last version: #{@last_version}"
    
    puts "Fetching milestone from GitHub..."
    milestone = fetch_milestone
    puts "Found milestone: #{milestone['title']} (##{milestone['number']})"
    
    puts "Fetching issues for milestone..."
    all_issues = fetch_issues_for_milestone(milestone['number'])
    puts "Found #{all_issues.length} issues/pull requests"
    
    # Count dependency PRs
    dependency_prs_count = all_issues.count do |issue|
      issue['pull_request'] && issue['labels'].any? { |label| label['name'] == 'dependencies' }
    end
    
    # Build sections
    puts "Building sections..."
    fixed_issues_section = build_fixed_issues_section(all_issues)
    merged_prs_section = build_merged_prs_section(all_issues)
    dependency_updates_section = build_dependency_updates_section(all_issues)
    stats_section = build_stats_section(milestone, all_issues, dependency_prs_count)
    
    # Read and update release notes
    release_notes_file = File.join(@docs_dir, 'pages', 'release_notes.md')
    unless File.exist?(release_notes_file)
      puts "ERROR: #{release_notes_file} not found"
      exit 1
    end
    
    puts "Updating #{release_notes_file}..."
    release_notes = File.read(release_notes_file)
    
    release_notes = insert(release_notes, "### 🐛️ Fixed Issues", "### 🚨️ API Changes", fixed_issues_section)
    release_notes = insert(release_notes, "### ✨️ Merged pull requests", "### 📦️ Dependency updates", merged_prs_section)
    release_notes = insert(release_notes, "### 📦️ Dependency updates", "### 📈️ Stats", dependency_updates_section)
    release_notes = insert(release_notes, "### 📈️ Stats", "{% endtocmaker %}", stats_section)
    
    File.write(release_notes_file, release_notes)
    
    puts "✓ Release notes generated successfully!"
  end
end

# Main execution
if __FILE__ == $0
  if ARGV.length != 2
    puts "Usage: #{$0} <last_version> <new_version>"
    puts "Example: #{$0} 7.30.0 7.31.0"
    exit 1
  end
  
  last_version = ARGV[0]
  release_version = ARGV[1]
  
  docs_dir = File.expand_path(File.dirname(__FILE__))
  generator = ReleaseNotesGenerator.new(docs_dir, last_version, release_version)
  generator.run
end
