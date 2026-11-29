import { Link, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth";
import { AdminLayout, OrgDetail, OrgTree } from "./pages/Admin";
import AdminTournament from "./pages/AdminTournament";
import Scorer from "./pages/Scorer";
import Home from "./pages/Home";
import Login from "./pages/Login";
import MatchPage from "./pages/MatchPage";
import TournamentPage from "./pages/TournamentPage";

export default function App() {
  const { me } = useAuth();
  return (
    <>
      <header className="top">
        <Link to="/" className="brand">creaseos</Link>
        <nav>
          <Link to="/">Tournaments</Link>
          <Link to={me ? "/admin" : "/login"}>{me ? "Admin" : "Sign in"}</Link>
        </nav>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/tournaments/:id" element={<TournamentPage />} />
          <Route path="/matches/:id" element={<MatchPage />} />
          <Route path="/login" element={<Login />} />
          <Route path="/admin" element={<AdminLayout />}>
            <Route index element={<OrgTree />} />
            <Route path="orgs/:orgId" element={<OrgDetail />} />
            <Route path="tournaments/:id" element={<AdminTournament />} />
            <Route path="tournaments/:tournamentId/matches/:matchId/score" element={<Scorer />} />
          </Route>
          <Route path="*" element={<p className="muted">Page not found.</p>} />
        </Routes>
      </main>
    </>
  );
}
